"""Turns the AI loop's decision log into the measures of the Epic 0 design, S0.2.5, criterion 2, each by the loop
contract's definition in its section 10, and its "As built" readings there, and nothing else.

Usage: python spikes/decision_log_measures.py <day file> [<day file> ...]

The day files are decision-log/<yyyy-mm-dd>.jsonl in the Paper plugin's data folder (contract, section 5). They are read
in date order, the order of their names, as one log, so a session that runs past midnight is one session. Every line is
read: one that is not a JSON object, names a line kind the contract's section 5 does not list, has a `line` that is not
text, a `companion` that is neither text nor null, an `event_made` whose `event_id` is not text, a `tier` that is not
its kind's, or lacks a field its kind must have stops the script with the file and the line number (exit status 2). No
line is ever skipped.

A time that goes back is never silent and never in a number: each line whose `t` is earlier than the line before it,
across files too, and each line whose UTC date is not its file's date, is printed first, with file and line; a span that
crosses one is kept out of the counts and listed; the script then ends with exit status 3.

The measures, by the contract's section 10 and its "As built" readings:
- Hour of play: attached time while the owner's companion exists. A stretch starts at an `attached` line that names a
  companion, or, after one that names none or after `/companion fresh` or the owner leaving and joining again with no
  `gone` since, at the next `companion_made`. It ends at a `gone`, at a `companion_ended` for the companion it is for (any
  companion when it is for none), and at a new run of the loop at the latest time before it; a stretch still open at the
  end of the files read ends at the latest time read.
- A new run of the loop (a restart of the server, which writes no line of its own): a `companion_ended` with
  `server_stop`; an `attached` with no `gone` since the `attached` before it; a `companion_made` for a companion made
  with no `companion_ended` since (the end was lost in a crash). An order after a new run is never paired with a request
  from before it. A request whose `event_id` was seen before is a request of its own, and "a new run of the loop assumed
  at <file>:<line>" is printed.
- Time from a request to its order: from a request's `event_made` line to the first `order_received` line for its
  `event_id` in the same run, matched to the newest request with that id; an order whose `event_id` is not text (it is
  written as the AI sent it) answers no request. The count, the median, the ninetieth
  percentile (nearest rank: the value at place ceil(0.9 n) of the n times in order), the longest, and each one over 120
  seconds.
- Decision: one `order_received` line, whatever its outcome. Decisions, and decisions per hour of play.
- Unbroken session: a stretch of attached time with no break. A break is a request with no `order_received` within 120
  seconds of its `made_at` (open point h2), at the moment the 120 seconds run out, unless within them an order the owner
  typed dropped it (`event_dropped` with `why` `typed_order`, N11), or the AI went or the companion ended and dropped it
  (`ai_gone`, `companion_ended`; N7); a `gone` line; or a restart of the loop. The longest unbroken session, and every
  break with its kind and time.
- Restarting the loop: an `attached` line that follows a `gone` line for the same companion; or a `client_connected`
  line while attached.
- Escalations: `event_made` lines of tier 1 (a row of the table decided to escalate; a `returned` event is tier 0), and escalations per hour of play.
- The share of lines at each tier the log can count (section 5, "Tiers"): 1 from `table_row` and `event_made` lines;
  `ai` from `order_received` lines only, the contract's decisions; `owner` from `order_typed` and the `event_made` lines
  of tier `owner` (a request); 0 from the lines of game code: `companion_made`, `companion_ended`, `client_connected`,
  `wait_replaced`, `event_dropped`, `server_busy`, `job_ended`, `companion_died`, `companion_returned` and `error`, and
  the `event_made` lines of tier 0 (a `returned` event, which the game makes itself and which is no escalation).
- Server busy: the `server_busy` lines (section 6: each answer writes one, so a slow server shows here), counted in all
  and by the tool that was busy.
- Completed goal (N12): a `goal_finished` event whose `reason_code` is `count_reached`, counted from its `event_made`
  line.
"""
import json
import math
import pathlib
import re
import statistics
import sys
from datetime import datetime, timedelta, timezone

BAD_LINE = 2
TIME_WENT_BACK = 3
ANSWER_LIMIT = timedelta(seconds=120)
TIME_FORM = '%Y-%m-%dT%H:%M:%S.%f%z'
DAY_FILE = re.compile(r'^(\d{4}-\d{2}-\d{2})\.jsonl$')

# The contract's section 5: every line's fields, then each kind's own, and each kind's tier.
EVERY_LINE = ('t', 'line', 'companion', 'tier')
FIELDS = {
    'companion_made': ('why',),
    'companion_ended': ('why',),
    'client_connected': ('client',),
    'attached': ('client',),
    'gone': ('why',),
    'wait_replaced': (),
    'event_made': ('event_id', 'kind', 'version', 'snapshot'),
    'event_sent': ('event_id', 'version', 'snapshot'),
    'event_dropped': ('event_id', 'why'),
    'order_received': ('event_id', 'word', 'kind', 'count', 'outcome', 'effects', 'version', 'model'),
    'server_busy': ('tool',),
    'order_typed': ('word', 'outcome', 'version'),
    'table_row': ('row', 'decision'),
    'job_ended': ('errand', 'reason_code', 'reason', 'tally'),
    'companion_died': ('at', 'cause', 'by', 'job'),
    'companion_returned': ('at',),
    'error': ('code',),
}
TIERS = {
    'companion_made': 0, 'companion_ended': 0, 'client_connected': 0, 'attached': 'ai', 'gone': 'ai',
    'wait_replaced': 0, 'event_sent': 'ai', 'event_dropped': 0, 'order_received': 'ai', 'server_busy': 0,
    'order_typed': 'owner', 'table_row': 1, 'job_ended': 0, 'companion_died': 0, 'companion_returned': 0, 'error': 0,
}
# The one place the tier 0 kinds are named: the lines of game code (contract, section 5). The count and the report's
# sentence both come from here, so a kind added to TIERS as 0 is counted and named, and the two cannot disagree.
TIER_0_KINDS = tuple(kind for kind, tier in TIERS.items() if tier == 0)
# The contract's section 2: the fields of each kind of event, on its event_made line.
EVENT_FIELDS = {
    'request': ('words',),
    'goal_finished': ('errand', 'reason_code', 'reason', 'tally'),
    'timer': (),
    'no_row_matches': ('what',),
    'returned': ('left_because', 'jobs_dropped'),
}
# The event kinds the game makes itself, not a row of the table (contract, section 5): their event_made line is tier 0,
# and it is no escalation. Every other event that is not a request is tier 1.
GAME_MADE_EVENTS = ('returned',)
# N12: a completed goal is a gather that reached its count. The errands the gather order starts, as a goal_finished
# event names them (the errand's own name); a craft and a smelt also end with count_reached and are not gathers.
GATHER_ERRANDS = ('gather wood', 'gather crops')
# The forms of a craft's and a smelt's errand name ("craft 4 oak_planks", "smelt iron_ore"): they end with count_reached
# too and are not completed goals. An errand of none of these names is not counted either, and is printed.
MADE_ERRAND_PREFIXES = ('craft ', 'smelt ')
# Section 5, server_busy: for give_order the event and the word; for wait_for_event the event.
BUSY_FIELDS = {'give_order': ('event_id', 'word'), 'wait_for_event': ('event_id',), 'get_status': ()}
# Which rows of the events table write a table_row line (the Epic 0 design, S0.2.5, criterion 9), so the count of table
# decisions says which rows it covers.
TABLE_ROWS_COUNTED = ('1', '2', '4', '14')
TABLE_ROWS_NOT_WRITTEN = ('3, 5 and 5a: carried out by the errands and the idle ticks, not by the table\'s answer; '
                          '3a: asked on every tick the owner is far; 6, 13 and 14 with an AI: their event_made line')


class BadLine(Exception):
    """A line the script cannot read: it names the file and the line."""


def read_lines(paths):
    """Every line of the files, in date order. Each record keeps its place as `_where`, `file:line`. Stops at the
    first bad line."""
    records = []
    for path in sorted(paths, key=lambda named: pathlib.Path(named).name):
        with open(path, 'rb') as file:
            for number, raw in enumerate(file, 1):
                try:
                    text = raw.decode('utf-8')
                except UnicodeDecodeError:
                    raise BadLine(f'{path}:{number}: not UTF-8') from None
                record = checked(path, number, text)
                record['_where'] = f'{path}:{number}'
                record['_file'] = pathlib.Path(path).name
                records.append(record)
    return records


def checked(path, number, text):
    where = f'{path}:{number}'
    try:
        record = json.loads(text)
    except ValueError as error:
        raise BadLine(f'{where}: not JSON ({error})') from None
    if not isinstance(record, dict):
        raise BadLine(f'{where}: not a JSON object')
    missing = [name for name in EVERY_LINE if name not in record]
    if missing:
        raise BadLine(f'{where}: no {", ".join(missing)}')
    kind = record['line']
    if not isinstance(kind, str):
        raise BadLine(f'{where}: line is not text: {kind!r}')
    if record['companion'] is not None and not isinstance(record['companion'], str):
        # The owner's player ID, or null (the contract's section 5): the companions are kept by it.
        raise BadLine(f'{where}: companion is neither text nor null: {record["companion"]!r}')
    if kind not in FIELDS:
        raise BadLine(f'{where}: "{kind}" is not a line kind of the contract\'s section 5')
    needed = list(FIELDS[kind])
    # The event's kind and the busy tool are looked up by their text; anything else (a list or an object cannot be
    # looked up at all) is unknown.
    if kind == 'event_made':
        if not isinstance(record.get('kind'), str) or record['kind'] not in EVENT_FIELDS:
            raise BadLine(f'{where}: event_made of an unknown kind {record.get("kind")!r}')
        needed += EVENT_FIELDS[record['kind']]
    if kind == 'server_busy':
        if not isinstance(record.get('tool'), str) or record['tool'] not in BUSY_FIELDS:
            raise BadLine(f'{where}: server_busy for an unknown tool {record.get("tool")!r}')
        needed += BUSY_FIELDS[record['tool']]
    missing = [name for name in needed if name not in record]
    if missing:
        raise BadLine(f'{where}: a {kind} line with no {", ".join(missing)}')
    if kind == 'event_made' and not isinstance(record['event_id'], str):
        # The game makes every event's id as text, and the requests are kept by it.
        raise BadLine(f'{where}: event_id is not text: {record["event_id"]!r}')
    if kind == 'event_made' and record['kind'] == 'goal_finished' and not isinstance(record['errand'], str):
        # The completed goals (N12) are read from the errand's name.
        raise BadLine(f'{where}: errand is not text: {record["errand"]!r}')
    if kind == 'event_made':
        expected = 'owner' if record['kind'] == 'request' else 0 if record['kind'] in GAME_MADE_EVENTS else 1
    else:
        expected = TIERS[kind]
    if type(record['tier']) is not type(expected) or record['tier'] != expected:
        raise BadLine(f'{where}: tier {record["tier"]!r} is not a {kind} line\'s, {expected!r}')
    try:
        record['t'] = datetime.strptime(record['t'], TIME_FORM).astimezone(timezone.utc)
    except (TypeError, ValueError, OverflowError):
        raise BadLine(f'{where}: t {record["t"]!r} is not UTC ISO 8601 with milliseconds') from None
    return record


def time_findings(records):
    """Each place a time goes back, and each line whose UTC date is not its file's, in file and line order."""
    found = []
    for i, record in enumerate(records):
        if i and record['t'] < records[i - 1]['t']:
            size = (records[i - 1]['t'] - record['t']).total_seconds()
            found.append(f'time goes back at {record["_where"]} by {size:.3f} s')
        named = DAY_FILE.match(record['_file'])
        if named and record['t'].date().isoformat() != named.group(1):
            found.append(f'date is not the file\'s at {record["_where"]}: {record["t"].date().isoformat()}')
    return found


def runs_and_stretches(records):
    """Gives each record its run of the loop (`_run`), and returns the stretches of attached time while a companion
    exists, as [start, end, companion, where it ended], in order."""
    found = []
    run = 0
    attached = False
    attached_for = None
    exists = {}
    open_stretch = None
    latest = None

    def close(end, where):
        nonlocal open_stretch
        if open_stretch is not None:
            open_stretch[1] = end
            open_stretch[3] = where
            found.append(open_stretch)
            open_stretch = None

    stopped = False
    for record in records:
        kind = record['line']
        key = record['companion']
        before = latest
        if stopped and kind != 'event_dropped':
            # A server stop's companion_ended line comes before the drops its end made (the contract's order,
            # section 5): those drops stay with the run that ended, and the next run begins after them.
            run += 1
            stopped = False
        if kind == 'attached':
            if attached:
                close(before, record['_where'])
                run += 1
            attached = True
            attached_for = key
            if key is not None:
                exists[key] = True
                if open_stretch is None:
                    open_stretch = [record['t'], None, key, None]
        elif kind == 'gone':
            close(record['t'], record['_where'])
            attached = False
        elif kind == 'companion_ended':
            exists[key] = False
            if open_stretch is not None and (open_stretch[2] is None or open_stretch[2] == key):
                close(record['t'], record['_where'])
            if record['why'] == 'server_stop':
                stopped = True
                attached = False
        elif kind == 'companion_made':
            if exists.get(key):
                close(before, record['_where'])
                run += 1
                attached = False
            exists[key] = True
            if attached and open_stretch is None and attached_for in (None, key):
                attached_for = key
                open_stretch = [record['t'], None, key, None]
        record['_run'] = run
        latest = record['t'] if latest is None else max(latest, record['t'])
    if open_stretch is not None:
        close(latest, records[-1]['_where'])
    return found


def requests(records):
    """Each request as its own record: event id, run, made_at and where, the time and place of its first order in its
    run, and the times of a typed drop and of a drop for the AI going or the companion ending. Also the places where a
    repeated id was taken as a new run."""
    found = []
    newest = {}
    new_runs = []
    for record in records:
        kind = record['line']
        if kind == 'event_made' and record['kind'] == 'request':
            if record['event_id'] in newest:
                new_runs.append(record['_where'])
            request = {'id': record['event_id'], 'run': record['_run'], 'made': record['t'], 'where': record['_where'],
                       'answered': None, 'answered_where': None, 'typed_drop': None, 'end_drop': None}
            found.append(request)
            newest[record['event_id']] = request
            continue
        # An order's event_id is as the AI sent it (the contract's section 5): one that is not text answers no request.
        event_id = record.get('event_id')
        is_answer = kind in ('order_received', 'event_dropped') and isinstance(event_id, str)
        request = newest.get(event_id) if is_answer else None
        if request is None or request['run'] != record['_run']:
            continue
        if kind == 'order_received' and request['answered'] is None:
            request['answered'] = record['t']
            request['answered_where'] = record['_where']
        elif kind == 'event_dropped' and record['why'] == 'typed_order' and request['typed_drop'] is None:
            request['typed_drop'] = record['t']
        elif kind == 'event_dropped' and record['why'] in ('ai_gone', 'companion_ended') and request['end_drop'] is None:
            request['end_drop'] = record['t']
    return found, new_runs


def inside(stretch_list, moment):
    return any(start <= moment <= end for start, end, _, _ in stretch_list)


def breaks(records, stretch_list, request_list):
    """Every break inside attached time, as (time, kind, what), in time order."""
    found = []
    for request in request_list:
        limit = request['made'] + ANSWER_LIMIT
        answered_in_time = request['answered'] is not None and request['answered'] <= limit
        dropped_by_owner = request['typed_drop'] is not None and request['typed_drop'] <= limit
        dropped_by_end = request['end_drop'] is not None and request['end_drop'] <= limit
        if not (answered_in_time or dropped_by_owner or dropped_by_end) and inside(stretch_list, limit):
            found.append((limit, 'request_unanswered', request['id']))
    for record in records:
        if record['line'] == 'gone':
            found.append((record['t'], 'gone', record['why']))
    found.extend((moment, 'restart', what) for moment, what in restart_moments(records))
    return sorted(found, key=lambda one: one[0])


def restart_moments(records):
    """Each restart of the loop (the contract's section 10): an `attached` line after a `gone` for the same companion,
    or a `client_connected` line while attached, whether or not a companion's stretch of play has begun."""
    found = []
    last_gone = None
    # Whether an AI is attached, followed in the log's order: a time can be shared by two lines (the game's times are
    # cut to milliseconds), the order cannot.
    attached_now = False
    for record in records:
        kind = record['line']
        if kind == 'gone':
            last_gone = record
            attached_now = False
        elif kind == 'attached':
            if last_gone is not None and last_gone['companion'] == record['companion']:
                found.append((record['t'], 'attached after gone'))
                last_gone = None
            attached_now = True
        elif kind == 'companion_ended' and record['why'] == 'server_stop':
            attached_now = False
        elif kind == 'client_connected' and attached_now:
            found.append((record['t'], 'client connected while attached'))
    return found


def longest_session(stretch_list, break_list):
    """(length, start, end) of the longest stretch of attached time between breaks, or None with no attached time."""
    best = None
    for start, end, _, _ in stretch_list:
        cuts = [start] + sorted(moment for moment, _, _ in break_list if start < moment < end) + [end]
        for begin, finish in zip(cuts, cuts[1:]):
            if best is None or finish - begin > best[0]:
                best = (finish - begin, begin, finish)
    return best


def tier_counts(records):
    counts = {0: 0, 1: 0, 'ai': 0, 'owner': 0}
    for record in records:
        kind, tier = record['line'], record['tier']
        if kind in ('table_row', 'event_made'):
            counts[tier] += 1
        elif kind == 'order_received':
            counts['ai'] += 1
        elif kind == 'order_typed':
            counts['owner'] += 1
        elif kind in TIER_0_KINDS:
            counts[0] += 1
    return counts


def server_busy_counts(records):
    counts = {'count': 0, **{tool: 0 for tool in BUSY_FIELDS}}
    for record in records:
        if record['line'] == 'server_busy':
            counts['count'] += 1
            counts[record['tool']] += 1
    return counts


def measures(records):
    """Every measure, as plain values."""
    all_stretches = runs_and_stretches(records) if records else []
    stretch_list = [one for one in all_stretches if one[1] >= one[0]]
    before_start = [(one[3], (one[1] - one[0]).total_seconds()) for one in all_stretches if one[1] < one[0]]
    hours = sum(((end - start) for start, end, _, _ in stretch_list), timedelta()).total_seconds() / 3600
    request_list, new_runs = requests(records)
    answered = [r for r in request_list if r['answered'] is not None]
    times = sorted((r['answered'] - r['made']).total_seconds() for r in answered if r['answered'] >= r['made'])
    break_list = breaks(records, stretch_list, request_list)
    decisions = sum(1 for record in records if record['line'] == 'order_received')
    escalations = sum(1 for record in records if record['line'] == 'event_made' and record['tier'] == 1)
    return {
        'time_findings': time_findings(records),
        'new_runs': new_runs,
        'hours_of_play': hours,
        'stretches_before_start': before_start,
        'answer_times': {
            'count': len(times),
            'median': statistics.median(times) if times else None,
            'ninetieth': times[math.ceil(0.9 * len(times)) - 1] if times else None,
            'longest': times[-1] if times else None,
            'over_120': [(r['id'], (r['answered'] - r['made']).total_seconds()) for r in answered
                         if r['answered'] - r['made'] > ANSWER_LIMIT],
            'before_made': [(r['id'], r['answered_where'], (r['answered'] - r['made']).total_seconds()) for r in answered
                            if r['answered'] < r['made']],
        },
        'decisions': decisions,
        'decisions_per_hour': decisions / hours if hours else None,
        'longest_session': longest_session(stretch_list, break_list),
        'breaks': break_list,
        'restarts': len(restart_moments(records)),
        'escalations': escalations,
        'escalations_per_hour': escalations / hours if hours else None,
        'tiers': tier_counts(records),
        'server_busy': server_busy_counts(records),
        'completed_goals': sum(1 for record in goals_reached(records) if record['errand'] in GATHER_ERRANDS),
        'goals_not_counted': [(record['errand'], record['_where']) for record in goals_reached(records)
                              if record['errand'] not in GATHER_ERRANDS
                              and not record['errand'].startswith(MADE_ERRAND_PREFIXES)],
    }


def per_hour(value):
    return 'no hours of play' if value is None else f'{value:.2f}'


def seconds(value):
    return '-' if value is None else f'{value:.3f} s'


def goals_reached(records):
    """The goal_finished events of errands that reached their count."""
    return [record for record in records if record['line'] == 'event_made' and record['kind'] == 'goal_finished'
            and record['reason_code'] == 'count_reached']


def report(found):
    times = found['answer_times']
    lines = list(found['time_findings'])
    lines += [f'a new run of the loop assumed at {where}' for where in found['new_runs']]
    lines.append(f'Hours of play: {found["hours_of_play"]:.4f}')
    lines += [f'  a stretch ended before it started, at {where}, by {-value:.3f} s: not counted'
              for where, value in found['stretches_before_start']]
    lines.append(f'Request to order: {times["count"]} answered; median {seconds(times["median"])}; ninetieth percentile '
                 f'{seconds(times["ninetieth"])}; longest {seconds(times["longest"])}')
    lines += [f'  over 120 s: {event_id} {seconds(value)}' for event_id, value in times['over_120']]
    lines += [f'  not counted: {event_id} answered at {where}, {-value:.3f} s before it was made'
              for event_id, where, value in times['before_made']]
    lines.append(f'Decisions: {found["decisions"]}; per hour of play: {per_hour(found["decisions_per_hour"])}')
    session = found['longest_session']
    lines.append('Longest unbroken session: none' if session is None else
                 f'Longest unbroken session: {session[0].total_seconds():.3f} s, from {stamp(session[1])} to {stamp(session[2])}')
    lines += [f'  break: {stamp(moment)} {kind} {what}' for moment, kind, what in found['breaks']]
    lines.append(f'Restarts of the loop: {found["restarts"]}')
    lines.append(f'Escalations: {found["escalations"]}; per hour of play: {per_hour(found["escalations_per_hour"])}')
    tiers = found['tiers']
    total = sum(tiers.values())
    shares = ', '.join(f'{tier}: {count} ({count / total:.0%})' if total else f'{tier}: 0' for tier, count in tiers.items())
    lines.append(f'Lines by tier: {shares}')
    lines.append(f'  Tier 0 is counted from the {", ".join(TIER_0_KINDS[:-1])} and {TIER_0_KINDS[-1]} lines '
                 '(loop contract, section 5).')
    lines.append('  The shares are of lines, so one decision can appear at two tiers (a typed order weighed by the table '
                 'is a table_row line at tier 1 and an order_typed line at tier owner).')
    lines.append('  Tiers 2 and 3 cannot be told apart in this log: the server sees neither which model answered nor '
                 'whether the sub-agent asked its session (loop contract, section 5); both are counted as ai.')
    lines.append(f'  Table decisions are counted from the table_row lines of rows {", ".join(TABLE_ROWS_COUNTED)}; '
                 f'no line is written for rows {TABLE_ROWS_NOT_WRITTEN}.')
    busy = found['server_busy']
    lines.append(f'Server busy answers: {busy["count"]} ({", ".join(f"{tool}: {busy[tool]}" for tool in BUSY_FIELDS)})')
    lines.append(f'Completed goals (N12): {found["completed_goals"]}')
    for errand, where in found['goals_not_counted']:
        lines.append(f'  not counted as a completed goal: "{errand}" at {where} (an errand neither a gather nor a craft'
                     ' or a smelt)')
    return '\n'.join(lines)


def stamp(moment):
    return moment.strftime('%Y-%m-%dT%H:%M:%S.') + f'{moment.microsecond // 1000:03d}Z'


def main(argv):
    if len(argv) < 2:
        print(__doc__.splitlines()[3], file=sys.stderr)
        return BAD_LINE
    try:
        records = read_lines(argv[1:])
    except BadLine as bad:
        print(f'stopped: {bad}', file=sys.stderr)
        return BAD_LINE
    except OSError as unreadable:
        print(f'stopped: {unreadable}', file=sys.stderr)
        return BAD_LINE
    found = measures(records)
    print(report(found))
    return TIME_WENT_BACK if found['time_findings'] else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
