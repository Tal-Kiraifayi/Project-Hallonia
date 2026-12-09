"""Turns the AI loop's decision log into the measures of the Epic 0 design, S0.2.5, criterion 2, each by the loop
contract's definition in its section 10, and nothing else.

Usage: python spikes/decision_log_measures.py <day file> [<day file> ...]

The day files are decision-log/<yyyy-mm-dd>.jsonl in the Paper plugin's data folder (contract, section 5). They are read
in date order, the order of their names, as one log, so a session that runs past midnight is one session. Every line is
read: one that is not a JSON object, names a line kind the contract's section 5 does not list, or lacks a field its kind
must have stops the script with the file and the line number (exit status 2). No line is ever skipped.

The measures, by the contract's section 10:
- Hour of play: attached time while the owner's companion exists, from an `attached` line to the first `gone` or
  `companion_ended` line after it, summed. Read here: a `companion_ended` ends it when it is for the companion the
  `attached` line names, or for any companion when that line names none; a stretch still open at the end of the log
  ends at the last line read.
- Time from a request to its order: from a request's `event_made` line to the first `order_received` line for its
  `event_id`. The count, the median, the ninetieth percentile (nearest rank: the value at place ceil(0.9 n) of the n
  times in order), the longest, and each one over 120 seconds.
- Decision: one `order_received` line, whatever its outcome. Decisions, and decisions per hour of play.
- Unbroken session: a stretch of attached time with no break. A break is a request with no `order_received` within 120
  seconds of its `made_at` (open point h2), at the moment the 120 seconds run out, unless an order the owner typed
  dropped it first (an `event_dropped` line with `why` `typed_order`, N11); a `gone` line; or a restart of the loop. The
  longest unbroken session, and every break with its kind and time.
- Restarting the loop: an `attached` line that follows a `gone` line for the same companion; or a `client_connected`
  line while attached.
- Escalations: `event_made` lines of tier 1 (a row of the table decided to escalate), and escalations per hour of play.
- The share of decisions at each tier the log can count (section 5, "Tiers"): 0 and 1 from `table_row` and `event_made`
  lines; `ai` from `order_received` lines, the contract's decisions; `owner` from the owner's lines, `order_typed`, and
  `event_made` of tier `owner` (a request).
- Completed goal (N12): a `goal_finished` event whose `reason_code` is `count_reached`, counted from its `event_made`
  line.
"""
import json
import math
import pathlib
import statistics
import sys
from datetime import datetime, timedelta, timezone

BAD_LINE = 2
ANSWER_LIMIT = timedelta(seconds=120)
TIME_FORM = '%Y-%m-%dT%H:%M:%S.%f%z'

# The contract's section 5: every line's fields, then each kind's own.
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
}
# The contract's section 2: the fields of each kind of event, on its event_made line.
EVENT_FIELDS = {
    'request': ('words',),
    'goal_finished': ('errand', 'reason_code', 'reason', 'tally'),
    'timer': (),
    'no_row_matches': ('what',),
}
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
    """Every line of the files, in date order, as (file, number, record). Stops at the first bad line."""
    records = []
    for path in sorted(paths, key=lambda named: pathlib.Path(named).name):
        with open(path, encoding='utf-8') as file:
            for number, text in enumerate(file, 1):
                records.append(checked(path, number, text))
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
    if kind not in FIELDS:
        raise BadLine(f'{where}: "{kind}" is not a line kind of the contract\'s section 5')
    needed = list(FIELDS[kind])
    if kind == 'event_made':
        if record.get('kind') not in EVENT_FIELDS:
            raise BadLine(f'{where}: event_made of an unknown kind {record.get("kind")!r}')
        needed += EVENT_FIELDS[record['kind']]
    if kind == 'server_busy':
        if record.get('tool') not in BUSY_FIELDS:
            raise BadLine(f'{where}: server_busy for an unknown tool {record.get("tool")!r}')
        needed += BUSY_FIELDS[record['tool']]
    missing = [name for name in needed if name not in record]
    if missing:
        raise BadLine(f'{where}: a {kind} line with no {", ".join(missing)}')
    try:
        record['t'] = datetime.strptime(record['t'], TIME_FORM).astimezone(timezone.utc)
    except (TypeError, ValueError):
        raise BadLine(f'{where}: t {record["t"]!r} is not UTC ISO 8601 with milliseconds') from None
    return record


def stretches(records):
    """The play stretches, as [start, end, companion] in time order."""
    found = []
    open_stretch = None
    for record in records:
        kind = record['line']
        if kind == 'attached' and open_stretch is None:
            open_stretch = [record['t'], None, record['companion']]
        elif open_stretch is not None and (kind == 'gone' or (kind == 'companion_ended' and (
                open_stretch[2] is None or record['companion'] == open_stretch[2]))):
            open_stretch[1] = record['t']
            found.append(open_stretch)
            open_stretch = None
    if open_stretch is not None:
        open_stretch[1] = records[-1]['t']
        found.append(open_stretch)
    return found


def requests(records):
    """Each request: its event id, made_at, the time of its first order (or None) and of a typed order's drop (or None)."""
    made = {}
    for record in records:
        kind = record['line']
        if kind == 'event_made' and record['kind'] == 'request':
            made[record['event_id']] = {'id': record['event_id'], 'made': record['t'], 'answered': None, 'typed_drop': None}
        elif kind == 'order_received' and record['event_id'] in made and made[record['event_id']]['answered'] is None:
            made[record['event_id']]['answered'] = record['t']
        elif kind == 'event_dropped' and record['why'] == 'typed_order' and record['event_id'] in made:
            made[record['event_id']]['typed_drop'] = record['t']
    return list(made.values())


def inside(stretch_list, moment):
    return any(start <= moment <= end for start, end, _ in stretch_list)


def breaks(records, stretch_list):
    """Every break inside attached time, as (time, kind, what), in time order."""
    found = []
    for request in requests(records):
        limit = request['made'] + ANSWER_LIMIT
        answered_in_time = request['answered'] is not None and request['answered'] <= limit
        dropped_by_owner = request['typed_drop'] is not None and request['typed_drop'] <= limit
        if not answered_in_time and not dropped_by_owner and inside(stretch_list, limit):
            found.append((limit, 'request_unanswered', request['id']))
    for record in records:
        if record['line'] == 'gone':
            found.append((record['t'], 'gone', record['why']))
    found.extend((moment, 'restart', what) for moment, what in restart_moments(records, stretch_list))
    return sorted(found, key=lambda one: one[0])


def restart_moments(records, stretch_list):
    found = []
    last_gone = None
    for record in records:
        kind = record['line']
        if kind == 'gone':
            last_gone = record
        elif kind == 'attached' and last_gone is not None and last_gone['companion'] == record['companion']:
            found.append((record['t'], 'attached after gone'))
            last_gone = None
        elif kind == 'client_connected' and any(start <= record['t'] < end for start, end, _ in stretch_list):
            found.append((record['t'], 'client connected while attached'))
    return found


def longest_session(stretch_list, break_list):
    """(length, start, end) of the longest stretch of attached time between breaks, or None with no attached time."""
    best = None
    for start, end, _ in stretch_list:
        cuts = [start] + sorted(moment for moment, _, _ in break_list if start < moment < end) + [end]
        for begin, finish in zip(cuts, cuts[1:]):
            if best is None or finish - begin > best[0]:
                best = (finish - begin, begin, finish)
    return best


def tier_counts(records):
    counts = {0: 0, 1: 0, 'ai': 0, 'owner': 0}
    for record in records:
        kind, tier = record['line'], record['tier']
        if kind in ('table_row', 'event_made') and tier in counts:
            counts[tier] += 1
        elif kind == 'order_received':
            counts['ai'] += 1
        elif kind == 'order_typed':
            counts['owner'] += 1
    return counts


def measures(records):
    """Every measure, as plain values."""
    stretch_list = stretches(records) if records else []
    hours = sum(((end - start) for start, end, _ in stretch_list), timedelta()).total_seconds() / 3600
    times = sorted((r['answered'] - r['made']).total_seconds() for r in requests(records) if r['answered'] is not None)
    break_list = breaks(records, stretch_list)
    decisions = sum(1 for record in records if record['line'] == 'order_received')
    escalations = sum(1 for record in records if record['line'] == 'event_made' and record['tier'] == 1)
    return {
        'hours_of_play': hours,
        'answer_times': {
            'count': len(times),
            'median': statistics.median(times) if times else None,
            'ninetieth': times[math.ceil(0.9 * len(times)) - 1] if times else None,
            'longest': times[-1] if times else None,
            'over_120': [(r['id'], (r['answered'] - r['made']).total_seconds()) for r in requests(records)
                         if r['answered'] is not None and r['answered'] - r['made'] > ANSWER_LIMIT],
        },
        'decisions': decisions,
        'decisions_per_hour': decisions / hours if hours else None,
        'longest_session': longest_session(stretch_list, break_list),
        'breaks': break_list,
        'restarts': len(restart_moments(records, stretch_list)),
        'escalations': escalations,
        'escalations_per_hour': escalations / hours if hours else None,
        'tiers': tier_counts(records),
        'completed_goals': sum(1 for record in records if record['line'] == 'event_made'
                               and record['kind'] == 'goal_finished' and record['reason_code'] == 'count_reached'),
    }


def per_hour(value):
    return 'no hours of play' if value is None else f'{value:.2f}'


def seconds(value):
    return '-' if value is None else f'{value:.3f} s'


def report(found):
    times = found['answer_times']
    lines = [
        f'Hours of play: {found["hours_of_play"]:.4f}',
        f'Request to order: {times["count"]} answered; median {seconds(times["median"])}; ninetieth percentile '
        f'{seconds(times["ninetieth"])}; longest {seconds(times["longest"])}',
    ]
    lines += [f'  over 120 s: {event_id} {seconds(value)}' for event_id, value in times['over_120']]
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
    lines.append(f'Decisions by tier: {shares}')
    lines.append('  Tiers 2 and 3 cannot be told apart in this log: the server sees neither which model answered nor '
                 'whether the sub-agent asked its session (loop contract, section 5); both are counted as ai.')
    lines.append(f'  Table decisions are counted from the table_row lines of rows {", ".join(TABLE_ROWS_COUNTED)}; '
                 f'no line is written for rows {TABLE_ROWS_NOT_WRITTEN}.')
    lines.append(f'Completed goals (N12): {found["completed_goals"]}')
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
    print(report(measures(records)))
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
