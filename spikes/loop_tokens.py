"""Tokens per completed goal, for one run of the AI loop: adds up the tokens of the loop's replies from the AI app's own
session records and divides them by the run's completed goals. Totals only (owner, 2026-12-10: "Yes, totals only
(Recommended)"); the measure is the Epic 0 design's, S0.2.5, criterion 3, and the loop contract's, section 10.

Usage: python spikes/loop_tokens.py <records file or folder> [...] --log <decision log, cut copy> [...]

Python 3.11 or later. Both must be given; there is no default place. The records are read where they are and nothing is
written. Of a folder, every .jsonl file in it and under it is read, in the order of their names, and no other file. Give
the one session's file and its folder, never the whole folder of records: another session's half-written line stops the
script. Read them after the run's `gone` line and at least a minute later, so that no reply is still being written. The
log is the decision log's day file (contract, section 5), or two for a run past midnight, cut to the one run.

What comes out is numbers and labels, never anything else a record holds: not its text, an account, a path, a name, or
an id. The few fields needed are taken by name as each line is parsed (`reply_line`) and the rest is dropped there. A
line that cannot be read is named by number only, "file 2, line 7": a file's name can hold a session's id. A model's
name, the app's and a tool's are printed only in a known form or from a known list. No error is shown raw, because its
message can quote a record and its traceback names paths.

Which replies are the loop's. Each loop is a sub-agent with a record file of its own, so the run is the one record file
that has replies with the app's own mark of the package's agent between the log's `attached` line and its `gone`. Its
marked replies that began in the run's window count: from `attached` less 120 seconds, for the loop's first reply, to
`gone`. A reply of another record file never does, not even in those 120 seconds, where the last replies of a loop
stopped just before can be. Files that hold a same reply (one file given twice, or a copy) are one record.
- The mark alone would add other runs; the window alone, every other session at work at that time; the tools' names
  would miss a reply that calls none. With no mark there is no figure, never a guess.
- Each reply's id counts once. One reply stands on several lines, one for each part of it, each repeating the same token
  numbers. If its lines ever differ, the largest of each kind is taken, whatever the order of the lines, because the
  counts only grow while a reply is written; how many replies that was is printed.
- A reply is in the window whole or not at all, by the time of its first line.
- Starting the loop, the main session's own replies in the window with the mark of the package's skill, is printed
  beside the loop's and never added to it. The same 120 seconds can hold the start of a loop stopped just before, in the
  same main session: the records do not tell the two starts apart, so it is in that row too.
- Four numbers, never one sum: a token read from the cache and a token put out are not the same thing.

No figure is given, and "not measurable" is printed with the reason, when the run cannot be told apart for certain: the
log has no `attached` line, more than one, or no `gone` after it, or its times go back; no marked reply is between the
two, or they are in two record files; the replies are of more than one main session; or the records hold no give_order
call, or fewer than the log has order_received lines. The marks are the app's own and are not documented, so the app's
version, from the log, is named in the results.

Completed goals are counted by `decision_log_measures.py`, between the same `attached` and `gone`. With none, the run's
sums are printed and the measure is not measurable.

Known limits. A goal finished in this run on an order given in the run before it is counted, though that order's tokens
are not in the sums. A loop marked gone that attaches again by itself keeps its record file: in a log cut to the second
period, its replies from the 120 seconds before are counted in, and a line under the figure says so.

Exit status: 0, figures given; 1, not measurable; 2, a line or a file it cannot read; 3, a wrong argument; 4, an error
in the script itself, of which only the kind is printed.
"""
import argparse
import json
import os
import pathlib
import re
import sys
from collections import Counter
from datetime import datetime, timedelta, timezone
from typing import NamedTuple

FIGURES = 0
NOT_MEASURABLE = 1
UNREADABLE = 2
WRONG_ARGUMENT = 3
UNEXPECTED = 4

USAGE = 'python spikes/loop_tokens.py <records file or folder> [...] --log <decision log, cut copy> [...]'
BEFORE_ATTACHED = timedelta(seconds=120)

# The app's own marks on a reply: the package's agent (ai/claude-code/agents/companion-minion.md), which is the loop,
# and the package's skill (ai/claude-code/skills/companion), which starts it.
LOOP_AGENT = 'hallonia:companion-minion'
STARTING_SKILL = 'hallonia:companion'
LOOP = 'loop'
STARTING = 'starting'

# The token numbers of a reply, as the record names them and as they are printed.
TOKEN_KINDS = {'input_tokens': 'input', 'output_tokens': 'output', 'cache_creation_input_tokens': 'cache written',
               'cache_read_input_tokens': 'cache read'}
# Far above what one reply can use; a larger number is not a token count, and is not printed.
MOST_TOKENS = 100_000_000

# The only names printed. A record can hold anything in these fields.
TOOLS = {f'mcp__plugin_hallonia_hallonia__{tool}': tool for tool in ('wait_for_event', 'give_order', 'get_status')}
OTHER_TOOL = 'other'
MODEL_FORM = re.compile(r'claude-(?:haiku|sonnet|opus|fable)-[0-9]{1,2}(?:-[0-9]{1,2})?(?:-[0-9]{8})?')
OTHER_MODEL = 'a name not of the known form'
APP = 'claude-code'
APP_VERSION_FORM = re.compile(r'[0-9]{1,4}(?:\.[0-9]{1,4}){1,3}')

TIME_FORM = re.compile(r'[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\.[0-9]{1,9})?'
                       r'(?:Z|[+-][0-9]{2}:[0-9]{2})')


class WrongArgument(Exception):
    """What is wrong with the arguments, in this script's own words and numbers."""


class Unreadable(Exception):
    """The place of what cannot be read: a file's number and a line's."""


class NotMeasurable(Exception):
    """Why the run has no figure, in this script's own words and numbers."""


class NotAsExpected(Exception):
    """A needed field is missing or of another type. It says nothing more: its line's place is all that is told."""


class ReplyLine(NamedTuple):
    """All that is kept of one line of a reply, with its file's number. The two ids are compared and never printed."""
    file: int
    part: str
    reply_id: str
    session: str
    time: datetime
    model: str
    tokens: tuple
    tools: dict


class Reply(NamedTuple):
    """One reply, from all its lines."""
    files: frozenset
    part: str
    sessions: frozenset
    time: datetime
    model: str
    tokens: tuple
    tools: dict
    lines_differ: bool


class Window(NamedTuple):
    """The run, as the decision log has it."""
    start: datetime
    end: datetime
    app: str
    orders: int
    goals: int


class Run(NamedTuple):
    """The run, as the records have it."""
    loop: list
    starting: list
    loop_left_out: int
    starting_left_out: int
    perhaps_of_the_period_before: int


def main(argv):
    """Runs the script and returns its exit status. Every error ends here, in this script's own words."""
    try:
        records, logs = arguments(argv[1:])
        return measure(records, logs)
    except WrongArgument as wrong:
        print(f'wrong argument: {wrong}\nusage: {USAGE}', file=sys.stderr)
        return WRONG_ARGUMENT
    except Unreadable as place:
        print(f'stopped: {place} cannot be read', file=sys.stderr)
        return UNREADABLE
    except (Exception, KeyboardInterrupt) as error:
        print(f'stopped: an unexpected error ({type(error).__name__})', file=sys.stderr)
        return UNEXPECTED


class QuietParser(argparse.ArgumentParser):
    """argparse's own message quotes the argument, which can be a path."""

    def error(self, message):
        raise WrongArgument('records and --log are both needed, and nothing else is taken')


def arguments(argv):
    """The record files and the decision logs the arguments name."""
    parser = QuietParser(usage=USAGE, allow_abbrev=False)
    parser.add_argument('records', nargs='+')
    parser.add_argument('--log', nargs='+', required=True)
    given = parser.parse_args(argv)
    records = [file for number, named in enumerate(given.records, 1) for file in record_files(number, named)]
    for number, named in enumerate(given.log, 1):
        if not os.path.isfile(named):
            raise WrongArgument(f'decision log {number} is not a file')
    return records, given.log


def record_files(number, named):
    if os.path.isfile(named):
        return [named]
    if not os.path.isdir(named):
        raise WrongArgument(f'records {number} is not a file or a folder')

    def stop(_):
        raise Unreadable(f'a folder of records {number}')

    found = sorted(pathlib.Path(folder, name) for folder, _, names in os.walk(named, onerror=stop) for name in names
                   if name.endswith('.jsonl'))
    if not found:
        raise WrongArgument(f'records {number} is a folder with no .jsonl file')
    return found


def measure(records, logs):
    """Prints the run's rows, all at the end so that a run that stops prints none, and returns the exit status."""
    rows = []
    try:
        for row in report(records, logs):
            rows.append(row)
        status = FIGURES
    except NotMeasurable as reason:
        rows.append(f'Tokens for each completed goal: not measurable: {reason}')
        status = NOT_MEASURABLE
    print('\n'.join(rows))
    return status


def report(records, logs):
    """The rows, in order, as far as the run can be told apart."""
    window = window_of(logs)
    yield f'App: {window.app}'
    yield (f'Window: {(window.end - window.start).total_seconds():.3f} s from attached to gone, and the '
           f'{BEFORE_ATTACHED.total_seconds():.0f} s before it')
    run = tell_apart(replies_of(reply_lines(records)), window)
    yield f'Model: {models_row(run.loop)}'
    yield f'Replies: {len(run.loop)}'
    if run.loop_left_out:
        yield ("  replies with the loop's mark outside the window or of another record file, left out: "
               f'{run.loop_left_out}')
    differing = sum(reply.lines_differ for reply in run.loop)
    if differing:
        yield f'  replies whose lines gave different numbers, the largest of each kind taken: {differing}'
    calls = tool_counts(run.loop)
    yield 'Tool calls: ' + ', '.join(f'{tool} {calls[tool]}' for tool in (*TOOLS.values(), OTHER_TOOL))
    sums = token_sums(run.loop)
    yield f"The loop's tokens: {tokens_row(sums)}"
    if run.perhaps_of_the_period_before:
        yield ('  this figure may include replies from the period before: '
               f'{replies_word(run.perhaps_of_the_period_before)} from the {BEFORE_ATTACHED.total_seconds():.0f} s '
               'before attached, and the same record file holds earlier ones')
    yield f'Starting the loop, not added in: {replies_word(len(run.starting))}; {tokens_row(token_sums(run.starting))}'
    if run.starting_left_out:
        yield f'  replies that start the loop outside the window, left out: {run.starting_left_out}'
    yield f'Completed goals: {window.goals}'
    if not window.goals:
        raise NotMeasurable('no completed goal')
    yield 'Tokens for each completed goal: ' + tokens_row(f'{tokens / window.goals:.1f}' for tokens in sums)


def tokens_row(numbers):
    return ', '.join(f'{kind} {number}' for kind, number in zip(TOKEN_KINDS.values(), numbers))


def models_row(replies):
    counts = Counter(reply.model for reply in replies)
    return ', '.join(f'{model} ({replies_word(counts[model])})'
                     for model in sorted(counts, key=lambda name: (name == OTHER_MODEL, name)))


def replies_word(count):
    return '1 reply' if count == 1 else f'{count} replies'


# The decision log


def window_of(logs):
    """The run's window and its counts, from the decision log. Reading it and counting its completed goals are the
    measures script's own."""
    # Imported here, so that a fault in it ends in `main` like every other; `python -I` leaves this folder out.
    sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
    sys.dont_write_bytecode = True  # a compiled file would be written beside the script, with its path in it
    import decision_log_measures
    try:
        lines = decision_log_measures.read_lines(logs)
    except decision_log_measures.BadLine as bad:
        raise Unreadable(log_place(str(bad), logs)) from None
    except OSError:
        raise Unreadable('the decision log') from None
    steps = decision_log_measures.time_findings(lines)
    if steps:
        raise NotMeasurable("times in the decision log that go back or are not of its file's date: "
                            f'{len(steps)}; decision_log_measures.py lists them')
    run = lines_of_the_run(lines)
    return Window(start=run[0]['t'], end=run[-1]['t'], app=app_name(run[0]['client']),
                  orders=sum(line['line'] == 'order_received' for line in run),
                  goals=decision_log_measures.measures(run)['completed_goals'])


def log_place(message, logs):
    """The measures script begins its message with `<path>:<line number>:`, and goes on with what it can quote."""
    for number, path in enumerate(logs, 1):
        if message.startswith(f'{path}:'):
            line = int(message.removeprefix(f'{path}:').partition(':')[0])
            return f'decision log {number}, line {line}'
    return 'the decision log'


def lines_of_the_run(lines):
    """The log's lines from its one `attached` line to the first `gone` after it."""
    starts = [place for place, line in enumerate(lines) if line['line'] == 'attached']
    if not starts:
        raise NotMeasurable('the decision log has no attached line')
    if len(starts) > 1:
        raise NotMeasurable(f'the decision log has {len(starts)} attached lines; give a copy cut to the one run')
    for place in range(starts[0], len(lines)):
        if lines[place]['line'] == 'gone':
            return lines[starts[0]:place + 1]
    raise NotMeasurable('the decision log has no gone line after its attached line')


def app_name(client):
    """The app and its version, as it named itself to the game (the contract, section 5, "Provider and model")."""
    version = client.get('version') if isinstance(client, dict) and client.get('name') == APP else None
    known = isinstance(version, str) and APP_VERSION_FORM.fullmatch(version)
    return f'{APP} {version}' if known else 'not named in the known form'


# The session records


def reply_lines(files):
    """The lines of the loop's replies and of the replies that start it. Stops at the first line it cannot read,
    whosever it is: a line that cannot be read may be the loop's."""
    for file_number, path in enumerate(files, 1):
        try:
            with open(path, 'rb') as file:
                for line_number, raw in enumerate(file, 1):
                    try:
                        line = reply_line(raw, file_number)
                    except (NotAsExpected, ValueError, OverflowError, RecursionError):
                        raise Unreadable(f'file {file_number}, line {line_number}') from None
                    if line is not None:
                        yield line
        except OSError:
            raise Unreadable(f'file {file_number}') from None


def reply_line(raw, file):
    """What is needed of one line of file number `file`, taken by name; None for a line that is no reply of the loop's
    or of its start. The parsed line goes no further than this function and those it calls."""
    line = json.loads(raw.decode('utf-8'))
    need(isinstance(line, dict))
    if text_or_none(line, 'type') != 'assistant':
        return None
    part = part_of(line)
    if part is None:
        return None
    message = line.get('message')
    need(isinstance(message, dict))
    return ReplyLine(file=file, part=part, reply_id=text(message, 'id'), session=text(line, 'sessionId'),
                     time=moment(text(line, 'timestamp')), model=model_name(text(message, 'model')),
                     tokens=token_counts(message.get('usage')), tools=tool_calls(message.get('content')))


def part_of(line):
    """The loop's own reply, one of the main session's that starts it, or neither."""
    agent, skill = text_or_none(line, 'attributionAgent'), text_or_none(line, 'attributionSkill')
    if agent == LOOP_AGENT:
        return LOOP
    if agent is None and skill == STARTING_SKILL and line.get('isSidechain') is not True:
        return STARTING
    return None


def need(as_expected):
    if not as_expected:
        raise NotAsExpected


def text_or_none(holder, name):
    value = holder.get(name)
    need(value is None or isinstance(value, str))
    return value


def text(holder, name):
    value = holder.get(name)
    need(isinstance(value, str))
    return value


def moment(written):
    need(TIME_FORM.fullmatch(written))
    return datetime.fromisoformat(written).astimezone(timezone.utc)


def model_name(name):
    return name if MODEL_FORM.fullmatch(name) else OTHER_MODEL


def token_counts(usage):
    need(isinstance(usage, dict))
    counts = tuple(usage.get(kind) for kind in TOKEN_KINDS)
    need(all(type(count) is int and 0 <= count <= MOST_TOKENS for count in counts))
    return counts


def tool_calls(content):
    """Each tool call's id with its tool: one of the package's three by name, any other as `other`."""
    need(isinstance(content, list) and all(isinstance(part, dict) for part in content))
    return {text(part, 'id'): TOOLS.get(text(part, 'name'), OTHER_TOOL) for part in content
            if part.get('type') == 'tool_use'}


# The run


def replies_of(lines):
    """Each reply once, by its id."""
    by_id = {}
    for line in lines:
        by_id.setdefault(line.reply_id, []).append(line)
    return [one_reply(its_lines) for its_lines in by_id.values()]


def one_reply(lines):
    return Reply(files=frozenset(line.file for line in lines),
                 part=LOOP if any(line.part == LOOP for line in lines) else STARTING,
                 sessions=frozenset(line.session for line in lines),
                 time=min(line.time for line in lines),
                 model=lines[0].model,
                 tokens=tuple(max(counts) for counts in zip(*(line.tokens for line in lines))),
                 tools={call: tool for line in lines for call, tool in line.tools.items()},
                 lines_differ=len({line.tokens for line in lines}) > 1)


def tell_apart(replies, window):
    """The run's replies, when every sign says that they are the run's and that they are all there."""
    marked = [reply for reply in replies if reply.part == LOOP]
    if not marked:
        raise NotMeasurable("no reply in the records carries the loop's mark")
    driving = [reply for reply in marked if window.start <= reply.time <= window.end]
    if not driving:
        raise NotMeasurable(f"the loop's mark is on {replies_word(len(marked))}, none of them between attached and "
                            'gone')
    records = [record for record in record_files_of(marked) if any(reply.files <= record for reply in driving)]
    if len(records) > 1:
        raise NotMeasurable(f"the loop's replies between attached and gone are in {len(records)} record files")
    own = [reply for reply in marked if reply.files <= records[0]]
    loop = [reply for reply in own if is_inside(reply, window)]
    sessions = frozenset().union(*(reply.sessions for reply in loop))
    if len(sessions) > 1:
        raise NotMeasurable(f"the loop's replies inside the window are of {len(sessions)} main sessions")
    orders = tool_counts(loop)['give_order']
    if not orders:
        raise NotMeasurable("the loop's replies hold no give_order call")
    if orders < window.orders:
        raise NotMeasurable(f'give_order calls in the records: {orders}, fewer than the order_received lines of the '
                            f'decision log: {window.orders}')
    starts = [reply for reply in replies if reply.part == STARTING and reply.sessions == sessions]
    starting = [reply for reply in starts if is_inside(reply, window)]
    return Run(loop=loop, starting=starting, loop_left_out=len(marked) - len(loop),
               starting_left_out=len(starts) - len(starting),
               perhaps_of_the_period_before=perhaps_of_the_period_before(own, window))


def perhaps_of_the_period_before(own, window):
    """How many of the replies counted can be of an earlier period of the same loop: those before attached, when its
    record file also holds replies from before the window. 0 when it holds none: then they are this period's own."""
    before_attached = [reply for reply in own if reply.time < window.start]
    counted = [reply for reply in before_attached if is_inside(reply, window)]
    return len(counted) if len(counted) < len(before_attached) else 0


def record_files_of(replies):
    """The record files the replies are in, each as the numbers of the files given that hold it: files with a same
    reply are one record."""
    records = []
    for reply in replies:
        same = [record for record in records if record & reply.files]
        records = [record for record in records if not record & reply.files] + [reply.files.union(*same)]
    return records


def is_inside(reply, window):
    return window.start - BEFORE_ATTACHED <= reply.time <= window.end


def tool_counts(replies):
    return Counter({call: tool for reply in replies for call, tool in reply.tools.items()}.values())


def token_sums(replies):
    return [sum(reply.tokens[kind] for reply in replies) for kind in range(len(TOKEN_KINDS))]


if __name__ == '__main__':
    sys.exit(main(sys.argv))
