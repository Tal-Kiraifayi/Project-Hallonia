"""Tests for loop_tokens: the token sums of one run of the loop, on records and decision logs made up here, with the
expected values worked out by hand in each test's comment; and that nothing but numbers and labels ever comes out.

    python test_loop_tokens.py

No record here is a real one. Every made-up value that must not come out holds the word LEAK, the folder the files are
in included, and every run of the script in these tests is checked for it (`run_script`).
"""
import contextlib
import io
import json
import os
import pathlib
import subprocess
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import loop_tokens  # noqa: E402  (the path line above has to come first)

SCRIPT = pathlib.Path(__file__).parent / 'loop_tokens.py'
LEAK = 'leak'
LOOP = 'hallonia:companion-minion'
SKILL = 'hallonia:companion'
SESSION = 'LEAK-session-a'
OTHER_SESSION = 'LEAK-session-b'
OWNER = 'LEAK-owner'
TOOL = 'mcp__plugin_hallonia_hallonia__'
MODEL = 'claude-haiku-5-5'

FIGURES, NOT_MEASURABLE, UNREADABLE, WRONG_ARGUMENT, UNEXPECTED = 0, 1, 2, 3, 4


def at(clock):
    return f'2026-01-05T{clock}Z'


def call(tool, call_id, prefix=TOOL):
    return {'type': 'tool_use', 'id': f'LEAK-{call_id}', 'name': prefix + tool, 'input': {'word': 'LEAK-input'}}


def reply(clock, reply_id, tokens=(1, 2, 3, 4), calls=(), agent=LOOP, skill=None, session=SESSION, model=MODEL):
    """One line of a reply. `tokens` are input, output, cache written, cache read. Every field the script has no
    business with is there, with a made-up value."""
    read, out, written, cached = tokens
    record = {
        'type': 'assistant', 'timestamp': at(clock), 'sessionId': session, 'isSidechain': agent is not None,
        'account': 'LEAK-account', 'accountUuid': 'LEAK-account-uuid', 'organizationUuid': 'LEAK-organization',
        'credential': 'LEAK-credential', 'cwd': 'C:\\LEAK-user\\LEAK-project', 'gitBranch': 'LEAK-branch',
        'aiTitle': 'LEAK-title', 'LEAK-unknown-field': 'LEAK-unknown-value',
        'message': {
            'id': f'LEAK-{reply_id}', 'model': model, 'role': 'assistant',
            'usage': {'input_tokens': read, 'output_tokens': out, 'cache_creation_input_tokens': written,
                      'cache_read_input_tokens': cached, 'service_tier': 'LEAK-tier'},
            'content': [{'type': 'text', 'text': 'LEAK-text'}, *calls],
        },
    }
    if agent is not None:
        record['attributionAgent'] = agent
    if skill is not None:
        record['attributionSkill'] = skill
    return record


def tool_result(clock, session=SESSION):
    return {'type': 'user', 'timestamp': at(clock), 'sessionId': session, 'cwd': 'LEAK-cwd', 'message': {
        'role': 'user', 'content': [{'type': 'tool_result', 'tool_use_id': 'LEAK-call', 'content': 'LEAK-result'}]}}


def log_line(line_kind, clock, tier, **fields):
    return {'t': at(clock), 'line': line_kind, 'companion': OWNER, 'tier': tier, **fields}


def attached(clock, client=None):
    return log_line('attached', clock, 'ai', client=client or {'name': 'claude-code', 'version': '2.1.335'})


def gone(clock):
    return log_line('gone', clock, 'ai', why='stop')


def order(clock, event_id='LEAK-event'):
    return log_line('order_received', clock, 'ai', event_id=event_id, word='gather', kind='wood', count=8,
                    outcome='started', effects=[], version=1, model='LEAK-model')


def goal(clock, errand='gather wood', reason_code='count_reached'):
    return log_line('event_made', clock, 1, event_id='LEAK-event', kind='goal_finished', version=1,
                    snapshot={'owner': 'LEAK-snapshot'}, errand=errand, reason_code=reason_code, reason='LEAK-reason',
                    tally='LEAK-tally')


# Attached 10:00:00 to gone 10:10:00, 600 s; two orders; two completed goals.
RUN = [attached('10:00:00.000'), order('10:01:00.000'), goal('10:04:00.000'), order('10:05:00.000'),
       goal('10:08:00.000', 'gather crops'), gone('10:10:00.000')]

# The loop's two replies of RUN, one give_order in each: input 10 + 20, output 100 + 201, written 1000 + 2000, read
# 5000 + 7000: 30, 301, 3000, 12000; for each of two goals 15.0, 150.5, 1500.0, 6000.0.
LOOP_REPLIES = [reply('10:00:50.000', 'r1', (10, 100, 1000, 5000), [call('give_order', 'c1')]),
                reply('10:04:50.000', 'r2', (20, 201, 2000, 7000), [call('give_order', 'c2')])]
LOOP_SUMS = "The loop's tokens: input 30, output 301, cache written 3000, cache read 12000"
GOAL_FIGURES = 'Tokens for each completed goal: input 15.0, output 150.5, cache written 1500.0, cache read 6000.0'


class RecordsTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory(prefix='LEAK-folder-')
        self.folder = pathlib.Path(self.temporary.name)

    def tearDown(self):
        self.temporary.cleanup()

    def write(self, name, lines):
        """A file of one JSON object a line. A line given as text or bytes is written as it is."""
        path = self.folder / name
        path.parent.mkdir(parents=True, exist_ok=True)
        raw = [line if isinstance(line, bytes) else line.encode() if isinstance(line, str)
               else json.dumps(line).encode() + b'\n' for line in lines]
        path.write_bytes(b''.join(raw))
        return path

    def records(self, lines, name='LEAK-records.jsonl'):
        return self.write(name, lines)

    def log(self, lines, name='2026-01-05.jsonl'):
        return self.write(f'LEAK-log/{name}', lines)

    def run_script(self, *arguments):
        """The script as a person runs it. Whatever the run, nothing of a record, a log, a file's name or path, or a
        traceback is in what it prints."""
        result = subprocess.run([sys.executable, str(SCRIPT), *map(str, arguments)], capture_output=True, text=True)
        self.assert_nothing_leaks(result.stdout + result.stderr)
        return result

    def run_inside(self, *arguments):
        """The script's main in this process, for the tests that put a fault in it: its status, stdout and stderr."""
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            try:
                status = loop_tokens.main(['loop_tokens.py', *map(str, arguments)])
            except KeyboardInterrupt:
                # It would end the test run with no test named.
                self.fail('a KeyboardInterrupt came out of the script')
        self.assert_nothing_leaks(out.getvalue() + err.getvalue())
        return status, out.getvalue(), err.getvalue()

    def assert_nothing_leaks(self, printed):
        self.assertNotIn(LEAK, printed.lower())
        self.assertNotIn('Traceback', printed)
        self.assertNotIn(str(SCRIPT.parent), printed)

    def measure(self, lines, log=None):
        return self.run_script(self.records(lines), '--log', self.log(RUN if log is None else log))

    def assert_figures(self, result, *rows):
        self.assertEqual((result.returncode, result.stderr), (FIGURES, ''))
        for row in rows:
            self.assertIn(row, result.stdout.splitlines())

    def assert_not_measurable(self, result, reason):
        self.assertEqual((result.returncode, result.stderr), (NOT_MEASURABLE, ''))
        self.assertEqual(result.stdout.splitlines()[-1], f'Tokens for each completed goal: not measurable: {reason}')
        self.assertNotIn('input', result.stdout)

    def assert_stopped(self, result, place):
        self.assertEqual((result.returncode, result.stdout), (UNREADABLE, ''))
        self.assertEqual(result.stderr, f'stopped: {place} cannot be read\n')


class NothingButTotalsTest(RecordsTest):
    """The hard rule. Each run below is also checked by `run_script`, as every run in this file is."""

    def test_the_made_up_values_are_in_what_the_script_reads(self):
        # Otherwise the tests of this class would show nothing.
        text = json.dumps([*LOOP_REPLIES, tool_result('10:02:00.000'), *RUN])
        for value in ('LEAK-account', 'LEAK-account-uuid', 'LEAK-organization', 'LEAK-credential', 'LEAK-user',
                      'LEAK-branch', 'LEAK-title', 'LEAK-text', 'LEAK-input', 'LEAK-result', 'LEAK-session-a',
                      'LEAK-unknown-field', 'LEAK-unknown-value', 'LEAK-r1', 'LEAK-c1', 'LEAK-owner', 'LEAK-event'):
            self.assertIn(value, text)
        self.assertIn('LEAK', str(self.records(LOOP_REPLIES)))

    def test_a_good_run(self):
        self.assert_figures(self.measure([*LOOP_REPLIES, tool_result('10:02:00.000')]), LOOP_SUMS, GOAL_FIGURES)

    def test_a_run_that_is_not_measurable(self):
        self.assert_not_measurable(self.measure([tool_result('10:02:00.000')]),
                                   "no reply in the records carries the loop's mark")

    def test_a_line_that_cannot_be_read(self):
        whole = json.dumps(LOOP_REPLIES[1])
        for name, bad in {
            'not JSON': 'LEAK-words\n',
            'half of a line': whole[:len(whole) // 2] + '\n',
            'not UTF-8': b'{"account": "LEAK-\xff"}\n',
            'text': '"LEAK-text"\n',
            'a list': '["LEAK-text"]\n',
            'an empty line': '\n',
            'nested too deep': '[' * 100_000 + '\n',
            'a number too long to read': '{"LEAK": ' + '9' * 5000 + '}\n',
        }.items():
            with self.subTest(name):
                self.assert_stopped(self.measure([LOOP_REPLIES[0], bad, LOOP_REPLIES[1]]), 'file 1, line 2')

    def test_a_needed_field_of_another_type(self):
        def with_message(name, value):
            return lambda record: record['message'].__setitem__(name, value)

        def with_usage(name, value):
            return lambda record: record['message']['usage'].__setitem__(name, value)

        def with_field(name, value):
            return lambda record: record.__setitem__(name, value)

        odd = {'LEAK-key': ['LEAK-value']}
        for name, change in {
            'type': with_field('type', odd),
            'attributionAgent': with_field('attributionAgent', odd),
            'attributionSkill': with_field('attributionSkill', odd),
            'sessionId': with_field('sessionId', odd),
            'sessionId, none': with_field('sessionId', None),
            'timestamp, an object': with_field('timestamp', odd),
            'timestamp, words': with_field('timestamp', 'LEAK-time'),
            'timestamp, no such day': with_field('timestamp', '2026-02-30T10:00:00Z'),
            'timestamp, no zone': with_field('timestamp', '2026-01-05T10:00:00'),
            'timestamp, before the first year in UTC': with_field('timestamp', '0001-01-01T00:00:00+14:00'),
            'message': with_field('message', 'LEAK-message'),
            'message.id': with_message('id', odd),
            'message.model': with_message('model', odd),
            'message.usage': with_message('usage', 'LEAK-usage'),
            'message.content': with_message('content', 'LEAK-content'),
            'a part': with_message('content', ['LEAK-part']),
            "a tool call's id": with_message('content', [{'type': 'tool_use', 'id': odd, 'name': 'LEAK'}]),
            "a tool call's name": with_message('content', [{'type': 'tool_use', 'id': 'LEAK', 'name': odd}]),
            'tokens as text': with_usage('input_tokens', 'LEAK-7'),
            'tokens as a fraction': with_usage('output_tokens', 1.5),
            'tokens true': with_usage('cache_read_input_tokens', True),
            'tokens below zero': with_usage('cache_creation_input_tokens', -1),
            'tokens past any reply': with_usage('output_tokens', 10 ** 300),
        }.items():
            with self.subTest(name):
                record = reply('10:02:00.000', 'r9')
                change(record)
                self.assert_stopped(self.measure([*LOOP_REPLIES, record]), 'file 1, line 3')

    def test_a_needed_field_left_out(self):
        for path in (('timestamp',), ('sessionId',), ('message',), ('message', 'id'), ('message', 'model'),
                     ('message', 'content'), ('message', 'usage'), ('message', 'usage', 'input_tokens'),
                     ('message', 'usage', 'output_tokens'), ('message', 'usage', 'cache_creation_input_tokens'),
                     ('message', 'usage', 'cache_read_input_tokens')):
            with self.subTest('.'.join(path)):
                record = reply('10:02:00.000', 'r9')
                holder = record
                for name in path[:-1]:
                    holder = holder[name]
                del holder[path[-1]]
                self.assert_stopped(self.measure([record]), 'file 1, line 1')

    def test_a_models_name_is_printed_only_in_the_known_form(self):
        for name in ('LEAK-model', 'claude-LEAK', 'claude-haiku-5-5 LEAK', 'claude-haiku-5-5\nLEAK', 'claude-haiku-LEAK',
                     '<LEAK>', 'claude-haiku-5-123456789'):
            with self.subTest(name):
                result = self.measure([LOOP_REPLIES[0], reply('10:04:50.000', 'r2', (20, 201, 2000, 7000),
                                                              [call('give_order', 'c2')], model=name)])
                self.assert_figures(result, 'Model: claude-haiku-5-5 (1 reply), a name not of the known form (1 reply)')

    def test_a_tools_name_is_printed_only_when_it_is_the_packages(self):
        # wait_for_event once, get_status once, the two give_orders, and five others: another server's give_order, a
        # name with more after it, a tool of the app, one with no name of the package, the package's own stop.
        others = [call('give_order', 'c4', 'mcp__LEAK-server__'), call('give_order-LEAK', 'c5'),
                  call('LEAK-tool', 'c6', ''), call('give_order', 'c7', ''), call('stop', 'c8')]
        result = self.measure([*LOOP_REPLIES, reply('10:06:00.000', 'r3', (0, 0, 0, 0), [
            call('wait_for_event', 'c3'), call('get_status', 'c9'), *others])])
        self.assert_figures(result, 'Tool calls: wait_for_event 1, give_order 2, get_status 1, other 5', LOOP_SUMS)

    def test_the_apps_name_and_version_are_printed_only_in_the_known_form(self):
        unknown = 'App: not named in the known form'
        for client, row in (({'name': 'claude-code', 'version': '2.1.335'}, 'App: claude-code 2.1.335'),
                            ({'name': 'LEAK-app', 'version': '2.1.335'}, unknown),
                            ({'name': 'claude-code', 'version': '2.1.335-LEAK'}, unknown),
                            ({'name': 'claude-code', 'version': ['LEAK']}, unknown),
                            ({'name': 'claude-code'}, unknown), ('LEAK-client', unknown)):
            with self.subTest(client=client):
                self.assert_figures(self.measure(LOOP_REPLIES, [attached('10:00:00.000', client), *RUN[1:]]), row)

    def test_a_bad_line_of_the_decision_log(self):
        for name, bad in {
            'not JSON': 'LEAK-words\n',
            'an unknown kind': log_line('LEAK-kind', '10:01:00.000', 0),
            'a field that quotes its value': {**order('10:01:00.000'), 'companion': ['LEAK-companion']},
            'a time with no fraction': {**order('10:01:00.000'), 't': '2026-01-05T10:01:00Z'},
            'not UTF-8': b'\xffLEAK\n',
        }.items():
            with self.subTest(name):
                self.assert_stopped(self.measure(LOOP_REPLIES, [RUN[0], bad, *RUN[1:]]), 'decision log 1, line 2')

    def test_a_wrong_argument(self):
        records, log = self.records(LOOP_REPLIES), self.log(RUN)
        empty = self.folder / 'LEAK-empty'
        empty.mkdir()
        missing = self.folder / 'LEAK-missing.jsonl'
        form = 'records and --log are both needed, and nothing else is taken'
        for name, arguments, says in (
            ('none', [], form),
            ('no records', ['--log', log], form),
            ('no log', [records], form),
            ('an unknown option', [records, '--log', log, '--LEAK-option'], form),
            ('an option cut short', [records, '--lo', log], form),
            ('no such records', [records, missing, '--log', log], 'records 2 is not a file or a folder'),
            ('a folder with no records', [empty, '--log', log], 'records 1 is a folder with no .jsonl file'),
            ('no such log', [records, '--log', missing], 'decision log 1 is not a file'),
            ('a folder as the log', [records, '--log', log, empty], 'decision log 2 is not a file'),
        ):
            with self.subTest(name):
                result = self.run_script(*arguments)
                self.assertEqual((result.returncode, result.stdout), (WRONG_ARGUMENT, ''))
                self.assertEqual(result.stderr.splitlines()[0], f'wrong argument: {says}')
                self.assertIn('usage: ', result.stderr)

    def test_an_error_nobody_foresaw(self):
        # The script's own reading fails with a value of a record in its message, or a person stops the script.
        arguments = self.records(LOOP_REPLIES), '--log', self.log(RUN)
        for error in (RuntimeError('LEAK-value'), KeyError('LEAK-value'), KeyboardInterrupt('LEAK-value')):
            name = type(error).__name__
            with self.subTest(name), mock.patch.object(loop_tokens, 'reply_line', side_effect=error):
                self.assertEqual(self.run_inside(*arguments),
                                 (UNEXPECTED, '', f'stopped: an unexpected error ({name})\n'))

    def test_a_file_the_system_will_not_open(self):
        # The system's own message names the file.
        arguments = self.records(LOOP_REPLIES), '--log', self.log(RUN)
        real_open = open

        def refuse_the_records(path, *rest, **named):
            if 'LEAK-records' in str(path):
                raise PermissionError(13, 'LEAK-denied', str(path))
            return real_open(path, *rest, **named)

        with mock.patch('builtins.open', refuse_the_records):
            self.assertEqual(self.run_inside(*arguments), (UNREADABLE, '', 'stopped: file 1 cannot be read\n'))

    def test_a_folder_the_system_will_not_list(self):
        # Left out in silence, its replies would be missing from the sums.
        self.records(LOOP_REPLIES)
        log = self.log(RUN)
        with mock.patch.object(os, 'scandir', side_effect=PermissionError(13, 'LEAK-denied', 'LEAK-path')):
            self.assertEqual(self.run_inside(self.folder, '--log', log),
                             (UNREADABLE, '', 'stopped: a folder of records 1 cannot be read\n'))

    def test_the_measures_script_missing_beside_this_one(self):
        copy = self.folder / 'LEAK-alone' / 'loop_tokens.py'
        copy.parent.mkdir()
        copy.write_bytes(SCRIPT.read_bytes())
        result = subprocess.run([sys.executable, str(copy), str(self.records(LOOP_REPLIES)), '--log',
                                 str(self.log(RUN))], capture_output=True, text=True)
        self.assert_nothing_leaks(result.stdout + result.stderr)
        self.assertEqual(result.returncode, UNEXPECTED)

    def test_python_run_isolated(self):
        # `python -I` leaves the script's own folder out of the places it imports from.
        result = subprocess.run([sys.executable, '-I', str(SCRIPT), str(self.records(LOOP_REPLIES)), '--log',
                                 str(self.log(RUN))], capture_output=True, text=True)
        self.assert_nothing_leaks(result.stdout + result.stderr)
        self.assert_figures(result, LOOP_SUMS, GOAL_FIGURES)

    def test_no_compiled_file_is_left_beside_the_script(self):
        # Python would write one for the measures script, with the folder's path in it. `-I` also sets aside an
        # environment that tells it not to.
        beside = self.folder / 'LEAK-scripts'
        beside.mkdir()
        for name in ('loop_tokens.py', 'decision_log_measures.py'):
            (beside / name).write_bytes((SCRIPT.parent / name).read_bytes())
        before = sorted(beside.rglob('*'))
        result = subprocess.run([sys.executable, '-I', str(beside / 'loop_tokens.py'), str(self.records(LOOP_REPLIES)),
                                 '--log', str(self.log(RUN))], capture_output=True, text=True)
        self.assert_nothing_leaks(result.stdout + result.stderr)
        self.assert_figures(result, LOOP_SUMS)
        self.assertEqual(sorted(beside.rglob('*')), before)


class OneReplyTest(RecordsTest):
    def test_a_reply_on_several_lines_counts_once(self):
        # r1 on three lines, each repeating its numbers, its one tool call on two of them: as if on one line.
        first = LOOP_REPLIES[0]
        result = self.measure([first, first, reply('10:00:51.000', 'r1', (10, 100, 1000, 5000)), LOOP_REPLIES[1]])
        self.assert_figures(result, LOOP_SUMS, 'Replies: 2', 'Model: claude-haiku-5-5 (2 replies)',
                            'Tool calls: wait_for_event 0, give_order 2, get_status 0, other 0')
        self.assertNotIn('different numbers', result.stdout)

    def test_different_numbers_for_one_reply_take_the_largest_of_each_kind_and_say_so(self):
        # r1 as 10, 1, 1000, 5000 while it was written, 10, 100, 1000, 5000 when done, then the early line once more:
        # 10, 100, 1000, 5000 whatever the order of the lines.
        early = reply('10:00:49.000', 'r1', (10, 1, 1000, 5000))
        result = self.measure([early, *LOOP_REPLIES, early])
        self.assert_figures(result, LOOP_SUMS, '  replies whose lines gave different numbers, the largest of each kind '
                                               'taken: 1')

    def test_the_tool_calls_of_all_a_replys_lines_are_counted(self):
        # r1 again, on a second line with another call: two calls, one reply.
        result = self.measure([*LOOP_REPLIES, reply('10:00:51.000', 'r1', (10, 100, 1000, 5000),
                                                    [call('wait_for_event', 'c3')])])
        self.assert_figures(result, LOOP_SUMS, 'Replies: 2',
                            'Tool calls: wait_for_event 1, give_order 2, get_status 0, other 0')


class WindowTest(RecordsTest):
    def test_the_window_is_from_two_minutes_before_attached_to_gone_both_ends_in_it(self):
        # In it: 09:58:00.000, 120 s before attached, and 10:10:00.000, the gone. Out of it by a millisecond:
        # 09:57:59.999 and 10:10:00.001. 1000 input tokens each.
        edge = (1000, 0, 0, 0)
        result = self.measure([*LOOP_REPLIES, reply('09:58:00.000', 'r3', edge), reply('10:10:00.000', 'r4', edge),
                               reply('09:57:59.999', 'r5', edge), reply('10:10:00.001', 'r6', edge)])
        self.assert_figures(result, "The loop's tokens: input 2030, output 301, cache written 3000, cache read 12000",
                            'Window: 600.000 s from attached to gone, and the 120 s before it', 'Replies: 4',
                            "  replies with the loop's mark outside the window or of another record file, left out: 2")

    def test_a_reply_is_in_the_window_whole_or_not_at_all_by_its_first_line(self):
        # r3 begins at 10:09:59 and its second line, with a call and more output, is past the gone: in, whole.
        result = self.measure([*LOOP_REPLIES, reply('10:10:02.000', 'r3', (0, 99, 0, 0), [call('wait_for_event', 'c3')]),
                               reply('10:09:59.000', 'r3', (0, 1, 0, 0))])
        self.assert_figures(result, "The loop's tokens: input 30, output 400, cache written 3000, cache read 12000",
                            'Tool calls: wait_for_event 1, give_order 2, get_status 0, other 0')

    def test_times_with_and_without_fractions_and_in_another_zone(self):
        # 10:10:00Z is the gone itself; 12:10:00.5+02:00 is 10:10:00.5 UTC, past it.
        whole, zoned = reply('10:00:00.000', 'r3', (1, 0, 0, 0)), reply('10:00:00.000', 'r4', (500, 0, 0, 0))
        whole['timestamp'] = '2026-01-05T10:10:00Z'
        zoned['timestamp'] = '2026-01-05T12:10:00.5+02:00'
        self.assert_figures(self.measure([*LOOP_REPLIES, whole, zoned]),
                            "The loop's tokens: input 31, output 301, cache written 3000, cache read 12000")

    def test_replies_with_the_mark_only_outside_the_window(self):
        self.assert_not_measurable(self.measure([reply('11:00:00.000', 'r1'), reply('09:00:00.000', 'r2')]),
                                   "the loop's mark is on 2 replies, none of them between attached and gone")

    def test_a_reply_before_attached_alone_does_not_tell_the_run(self):
        # 30 s before attached, where an earlier loop's last reply can be too: no reply since attached, no run.
        self.assert_not_measurable(self.measure([reply('09:59:30.000', 'r1', calls=[call('give_order', 'c1')])]),
                                   "the loop's mark is on 1 reply, none of them between attached and gone")

    def test_a_log_with_no_attached_line(self):
        self.assert_not_measurable(self.measure(LOOP_REPLIES, [order('10:01:00.000')]),
                                   'the decision log has no attached line')

    def test_an_empty_log(self):
        self.assert_not_measurable(self.measure(LOOP_REPLIES, []), 'the decision log has no attached line')

    def test_a_log_with_no_gone_line_after_attached(self):
        # A gone before the attached line belongs to an earlier run, so it does not end this one.
        for name, log in {'none': RUN[:-1], 'only before': [gone('09:00:00.000'), *RUN[:-1]]}.items():
            with self.subTest(name):
                self.assert_not_measurable(self.measure(LOOP_REPLIES, log),
                                           'the decision log has no gone line after its attached line')

    def test_two_attached_periods_in_one_log(self):
        log = [*RUN, attached('10:20:00.000'), gone('10:30:00.000')]
        self.assert_not_measurable(self.measure(LOOP_REPLIES, log),
                                   'the decision log has 2 attached lines; give a copy cut to the one run')

    def test_a_log_whose_times_go_back(self):
        # And one whose date is not its file's: the window's ends cannot be trusted.
        reason = 'times in the decision log that go back or are not of its file\'s date: 1; decision_log_measures.py ' \
                 'lists them'
        stepped = [RUN[0], order('10:05:00.000'), order('10:01:00.000'), gone('10:10:00.000')]
        self.assert_not_measurable(self.measure(LOOP_REPLIES, stepped), reason)
        misdated = self.log([RUN[0]], '2026-01-04.jsonl'), self.log(RUN[1:])
        self.assert_not_measurable(self.run_script(self.records(LOOP_REPLIES), '--log', *misdated), reason)

    def test_a_run_across_two_day_files(self):
        # Attached 23:59:00 on the 5th, gone 00:05:00 on the 6th: 360 s; the goal and the one order are on the 6th.
        def next_day(line):
            return {**line, 't': line['t'].replace('01-05', '01-06')}

        first = self.log([attached('23:59:00.000')])
        second = self.log([next_day(order('00:01:00.000')), next_day(goal('00:04:00.000')),
                           next_day(gone('00:05:00.000'))], '2026-01-06.jsonl')
        late = reply('00:00:30.000', 'r1', (10, 20, 30, 40), [call('give_order', 'c1')])
        late['timestamp'] = late['timestamp'].replace('01-05', '01-06')
        records = self.records([late])
        self.assert_figures(self.run_script(records, '--log', second, first),
                            'Window: 360.000 s from attached to gone, and the 120 s before it', 'Completed goals: 1')
        # A bad line is named by the place its file was given in, not by the order the files are read in.
        bad = self.log(['LEAK\n'], '2026-01-07.jsonl')
        self.assert_stopped(self.run_script(records, '--log', bad, second, first), 'decision log 1, line 1')


class OneRecordFileTest(RecordsTest):
    """Each loop is a sub-agent with a record file of its own, so the run is one record file."""
    LEFT_OUT = "  replies with the loop's mark outside the window or of another record file, left out: "

    def test_a_loop_started_again_30_seconds_after_another(self):
        # The earlier loop's last two replies, 09:59:00 and 09:59:30, are in the 120 s before this one's attached line,
        # in the same main session; so is this loop's own first reply, 09:59:58, 1 of each kind. The true figure is
        # this loop's alone: 30 + 1, 301 + 1, 3000 + 1, 12000 + 1; for each of two goals 15.5, 151.0, 1500.5, 6000.5.
        earlier = self.records([reply('09:59:00.000', 'a1', (700, 700, 700, 700), [call('give_order', 'a1')]),
                                reply('09:59:30.000', 'a2', (800, 800, 800, 800), [call('wait_for_event', 'a2')])],
                               'LEAK-a.jsonl')
        this = self.records([reply('09:59:58.000', 'r0', (1, 1, 1, 1)), *LOOP_REPLIES], 'LEAK-b.jsonl')
        log = self.log(RUN)
        for files in ((earlier, this), (this, earlier)):
            with self.subTest(first=files[0].name):
                self.assert_figures(self.run_script(*files, '--log', log), 'Replies: 3', self.LEFT_OUT + '2',
                                    'Tool calls: wait_for_event 0, give_order 2, get_status 0, other 0',
                                    "The loop's tokens: input 31, output 302, cache written 3001, cache read 12001",
                                    'Tokens for each completed goal: input 15.5, output 151.0, cache written 1500.5, '
                                    'cache read 6000.5')

    MAY_INCLUDE = "  this figure may include replies from the period before: "

    def test_a_loop_that_attached_again_by_itself_says_what_its_figure_may_include(self):
        # One record file, two periods: the first one's replies at 09:50:00, outside the window, and 09:59:30, in the
        # 120 s before this period's attached line. The records cannot tell that one from this period's own first
        # reply, so it is counted, 30 + 5, 301 + 5, 3000 + 5, 12000 + 5, and the figure says so right below itself.
        lines = [reply('09:50:00.000', 'p1', (700, 700, 700, 700), [call('give_order', 'p1')]),
                 reply('09:59:30.000', 'p2', (5, 5, 5, 5), [call('wait_for_event', 'p2')]), *LOOP_REPLIES]
        result = self.measure(lines)
        self.assert_figures(result, self.LEFT_OUT + '1')
        rows = result.stdout.splitlines()
        tokens = rows.index("The loop's tokens: input 35, output 306, cache written 3005, cache read 12005")
        self.assertEqual(rows[tokens + 1], self.MAY_INCLUDE + '1 reply from the 120 s before attached, and the same '
                                           'record file holds earlier ones')

    def test_no_such_line_when_nothing_of_a_period_before_can_be_counted(self):
        first = reply('09:59:58.000', 'r0')
        before = reply('09:50:00.000', 'p1')
        for case, lines in {'a first reply before attached, as every run has': [first, *LOOP_REPLIES],
                            'earlier replies, none in the 120 s before attached': [before, *LOOP_REPLIES]}.items():
            with self.subTest(case):
                result = self.measure(lines)
                self.assert_figures(result)
                self.assertNotIn('may include', result.stdout)

    def test_earlier_replies_of_another_record_file_are_no_period_before(self):
        other = self.records([reply('09:50:00.000', 'a1')], 'LEAK-a.jsonl')
        this = self.records([reply('09:59:58.000', 'r0'), *LOOP_REPLIES], 'LEAK-b.jsonl')
        result = self.run_script(other, this, '--log', self.log(RUN))
        self.assert_figures(result)
        self.assertNotIn('may include', result.stdout)

    def test_two_loops_at_once_in_one_main_session(self):
        two = self.records([LOOP_REPLIES[0]], 'LEAK-a.jsonl'), self.records([LOOP_REPLIES[1]], 'LEAK-b.jsonl')
        self.assert_not_measurable(self.run_script(*two, '--log', self.log(RUN)),
                                   "the loop's replies between attached and gone are in 2 record files")

    def test_copies_of_one_record_file_are_one_record(self):
        # A whole copy, and an older one that holds the first reply alone: each reply once, none left out. The older
        # one is first, so the two files that have nothing but it in common are joined by what they share with it.
        older = self.records([LOOP_REPLIES[0]], 'LEAK-a.jsonl')
        later = self.records([LOOP_REPLIES[1]], 'LEAK-b.jsonl')
        whole = self.records(LOOP_REPLIES, 'LEAK-c.jsonl')
        result = self.run_script(older, later, whole, '--log', self.log(RUN))
        self.assert_figures(result, LOOP_SUMS, GOAL_FIGURES, 'Replies: 2')
        self.assertNotIn('left out', result.stdout)

    def test_the_main_sessions_file_is_not_a_second_record_of_the_loop(self):
        main_file = self.records([reply('10:00:01.000', 's1', agent=None, skill=SKILL)], 'LEAK-a.jsonl')
        self.assert_figures(self.run_script(main_file, self.records(LOOP_REPLIES), '--log', self.log(RUN)), LOOP_SUMS)


class WhoseRepliesTest(RecordsTest):
    def test_another_session_inside_the_window_is_left_out(self):
        # The same machine, the same minutes, another session: its own replies, a sub-agent of another kind, and one
        # that calls a tool named as the package's. None has the loop's mark.
        many = (9999, 9999, 9999, 9999)
        others = [reply('10:03:00.000', 'r3', many, agent=None, session=OTHER_SESSION),
                  reply('10:03:01.000', 'r4', many, agent='LEAK-agent', session=OTHER_SESSION),
                  reply('10:03:02.000', 'r5', many, [call('give_order', 'c5')], agent=None, session=OTHER_SESSION)]
        self.assert_figures(self.measure([*others, *LOOP_REPLIES]), LOOP_SUMS, 'Replies: 2',
                            'Tool calls: wait_for_event 0, give_order 2, get_status 0, other 0',
                            'Starting the loop, not added in: 0 replies; input 0, output 0, cache written 0, cache read 0')

    def test_a_tool_of_the_package_with_no_mark_is_never_the_loop(self):
        unmarked = [reply('10:01:00.000', 'r1', calls=[call('give_order', 'c1')], agent=None)]
        self.assert_not_measurable(self.measure(unmarked), "no reply in the records carries the loop's mark")

    def test_the_mark_is_the_whole_name(self):
        near = [reply('10:01:00.000', 'r1', agent=LOOP + '-LEAK'), reply('10:02:00.000', 'r2', agent='companion-minion')]
        self.assert_not_measurable(self.measure(near), "no reply in the records carries the loop's mark")

    def test_starting_the_loop_stands_beside_and_is_never_added(self):
        # The main session's own file: two replies with the skill's mark, one of them on two lines, 3 + 4, 40 + 50,
        # 500 + 600, 6000 + 7000. Not counted as starting: its reply with no mark or another skill's, and the skill's
        # mark in another session, outside the window, on a sub-agent's line, or beside another agent's mark.
        # The loop's replies carry both marks here and stay the loop's.
        far = (9999, 0, 0, 0)
        start = reply('09:59:00.000', 's1', (3, 40, 500, 6000), [call('Agent', 'c8', '')], agent=None, skill=SKILL)
        sub_agent = {**reply('10:00:05.000', 's6', far, agent=None, skill=SKILL), 'isSidechain': True}
        other_agent = {**reply('10:00:06.000', 's7', far, agent='LEAK-agent', skill=SKILL), 'isSidechain': False}
        main_file = [start, start, reply('10:00:01.000', 's2', (4, 50, 600, 7000), agent=None, skill=SKILL),
                     reply('10:00:02.000', 's3', far, agent=None),
                     reply('10:00:03.000', 's4', far, agent=None, skill=SKILL, session=OTHER_SESSION),
                     reply('08:00:00.000', 's5', far, agent=None, skill=SKILL), sub_agent,
                     other_agent,
                     reply('10:00:07.000', 's8', far, agent=None, skill='LEAK-skill')]
        self.write('LEAK-project/LEAK-session-a.jsonl', main_file)
        self.write('LEAK-project/LEAK-session-a/subagents/agent-LEAK.jsonl',
                   [{**record, 'attributionSkill': SKILL} for record in LOOP_REPLIES])
        result = self.run_script(self.folder / 'LEAK-project', '--log', self.log(RUN))
        self.assert_figures(result, LOOP_SUMS, GOAL_FIGURES, 'Replies: 2',
                            'Starting the loop, not added in: 2 replies; input 7, output 90, cache written 1100, '
                            'cache read 13000', '  replies that start the loop outside the window, left out: 1')

    def test_two_main_sessions_with_the_mark_inside_the_window(self):
        self.assert_not_measurable(self.measure([*LOOP_REPLIES, reply('10:02:00.000', 'r3', session=OTHER_SESSION)]),
                                   "the loop's replies inside the window are of 2 main sessions")

    def test_one_reply_copied_into_a_second_session(self):
        # The same reply's id under two sessions, in a file of each: whose run it is cannot be told.
        copy = self.records([{**LOOP_REPLIES[0], 'sessionId': OTHER_SESSION}], 'LEAK-copy.jsonl')
        self.assert_not_measurable(self.run_script(copy, self.records(LOOP_REPLIES), '--log', self.log(RUN)),
                                   "the loop's replies inside the window are of 2 main sessions")

    def test_a_second_session_outside_the_window_does_not_matter(self):
        # Its replies, the loop's and the one that started it, are not this run's.
        other = self.records([reply('12:00:00.000', 'r3', session=OTHER_SESSION),
                              reply('11:59:00.000', 's3', agent=None, skill=SKILL, session=OTHER_SESSION)], 'LEAK-b.jsonl')
        result = self.run_script(self.records(LOOP_REPLIES), other, '--log', self.log(RUN))
        self.assert_figures(result, LOOP_SUMS, OneRecordFileTest.LEFT_OUT + '1')
        self.assertNotIn('that start the loop', result.stdout)

    def test_fewer_give_order_calls_than_the_log_received(self):
        # The log received two orders; the records hold one call: some of the loop's replies are missing from them.
        self.assert_not_measurable(self.measure(LOOP_REPLIES[:1]),
                                   'give_order calls in the records: 1, fewer than the order_received lines of the '
                                   'decision log: 2')

    def test_no_give_order_call_at_all(self):
        # Nor does the log have an order: 1 reply and 0 orders would pass as none missing, and shows nothing was driven.
        self.assert_not_measurable(self.measure([reply('10:01:00.000', 'r1', calls=[call('wait_for_event', 'c1')])],
                                                [RUN[0], goal('10:04:00.000'), RUN[-1]]),
                                   "the loop's replies hold no give_order call")

    def test_more_give_order_calls_than_the_log_received_is_no_fault(self):
        # A call the busy server answered writes no order_received line (contract, section 5).
        self.assert_figures(self.measure([*LOOP_REPLIES, reply('10:06:00.000', 'r3', (0, 0, 0, 0),
                                                               [call('give_order', 'c3')])]), LOOP_SUMS)

    def test_orders_before_attached_and_after_gone_are_not_asked_of_the_records(self):
        log = [order('09:59:00.000'), *RUN, order('10:10:01.000')]
        self.assert_figures(self.measure(LOOP_REPLIES, log), LOOP_SUMS)


class GoalsTest(RecordsTest):
    def test_four_numbers_for_each_goal_and_never_one_sum(self):
        # 30 + 301 + 3000 + 12000 = 15331, and half of it 7665.5: neither is printed.
        result = self.measure(LOOP_REPLIES)
        self.assert_figures(result, 'Completed goals: 2', GOAL_FIGURES)
        self.assertNotIn('15331', result.stdout)
        self.assertNotIn('7665', result.stdout)

    def test_no_completed_goal(self):
        # An errand that stopped early and a craft that reached its count are no completed goals (contract, N12). The
        # run is told apart, so its sums stand; there is nothing to divide by.
        log = [RUN[0], goal('10:01:00.000', reason_code='pack_full'), goal('10:02:00.000', 'craft 4 oak_planks'), RUN[-1]]
        result = self.measure(LOOP_REPLIES, log)
        self.assertEqual((result.returncode, result.stderr), (NOT_MEASURABLE, ''))
        self.assertIn(LOOP_SUMS, result.stdout.splitlines())
        self.assertEqual(result.stdout.splitlines()[-2:], ['Completed goals: 0', 'Tokens for each completed goal: not '
                                                                                 'measurable: no completed goal'])

    def test_the_count_is_the_measures_scripts_own(self):
        # Its answer is changed to 10, and the figures follow it: no second copy of the rule here.
        import decision_log_measures
        with mock.patch.object(decision_log_measures, 'measures', return_value={'completed_goals': 10}):
            status, out, _ = self.run_inside(self.records(LOOP_REPLIES), '--log', self.log(RUN))
        self.assertEqual(status, FIGURES)
        self.assertIn('Tokens for each completed goal: input 3.0, output 30.1, cache written 300.0, cache read 1200.0',
                      out.splitlines())

    def test_a_goal_of_an_earlier_run_left_in_the_log_is_not_counted(self):
        # The tail of an earlier run before the attached line: its tokens are outside the window, so is its goal.
        self.assert_figures(self.measure(LOOP_REPLIES, [goal('09:00:00.000'), gone('09:01:00.000'), *RUN]),
                            'Completed goals: 2', GOAL_FIGURES)


class FilesTest(RecordsTest):
    def test_an_empty_file(self):
        self.assert_not_measurable(self.measure([]), "no reply in the records carries the loop's mark")
        empty = self.records([], 'LEAK-empty.jsonl')
        self.assert_figures(self.run_script(empty, self.records(LOOP_REPLIES), '--log', self.log(RUN)), LOOP_SUMS)

    def test_a_half_written_last_line_stops_the_script(self):
        whole = json.dumps(LOOP_REPLIES[1])
        self.assert_stopped(self.measure([*LOOP_REPLIES, whole[:-20]]), 'file 1, line 3')

    def test_another_sessions_half_written_file_in_the_folder_stops_the_script(self):
        # Why the one session's file and folder are given, never the whole folder of records.
        self.write('LEAK-project/a.jsonl', LOOP_REPLIES)
        self.write('LEAK-project/b.jsonl', [json.dumps(reply('10:03:00.000', 'x1', agent=None, session=OTHER_SESSION))[:99]])
        self.assert_stopped(self.run_script(self.folder / 'LEAK-project', '--log', self.log(RUN)), 'file 2, line 1')

    def test_a_whole_last_line_with_no_line_end_is_read(self):
        self.assert_figures(self.measure([LOOP_REPLIES[0], json.dumps(LOOP_REPLIES[1])]), LOOP_SUMS)

    def test_a_folder_is_read_whole_and_only_its_jsonl_files(self):
        folder = self.folder / 'LEAK-project'
        self.write('LEAK-project/LEAK-a.jsonl', [reply('09:59:00.000', 's1', (3, 40, 500, 6000), agent=None, skill=SKILL)])
        self.write('LEAK-project/LEAK-a/subagents/agent-LEAK.jsonl', LOOP_REPLIES)
        self.write('LEAK-project/LEAK-a/subagents/agent-LEAK.meta.json', ['LEAK, not a record'])
        self.write('LEAK-project/LEAK-a/tool-results/LEAK.txt', ['LEAK, not a record'])
        self.write('LEAK-project/LEAK.jsonl.bak', ['LEAK, not a record'])
        self.assert_figures(self.run_script(folder, '--log', self.log(RUN)), LOOP_SUMS,
                            'Starting the loop, not added in: 1 reply; input 3, output 40, cache written 500, '
                            'cache read 6000')

    def test_a_bad_line_names_its_file_by_number(self):
        # The files in the order given, a folder's in the order of their names: the folder's are 1 and 2, the next 3.
        self.write('LEAK-project/a.jsonl', [LOOP_REPLIES[0]])
        self.write('LEAK-project/b.jsonl', [LOOP_REPLIES[1]])
        bad = self.records([tool_result('10:00:00.000'), 'LEAK\n'])
        self.assert_stopped(self.run_script(self.folder / 'LEAK-project', bad, '--log', self.log(RUN)), 'file 3, line 2')

    def test_a_file_given_twice_changes_nothing(self):
        records = self.records(LOOP_REPLIES)
        self.assert_figures(self.run_script(records, records, '--log', self.log(RUN)), LOOP_SUMS, GOAL_FIGURES)

    def test_a_line_with_no_type_is_no_reply(self):
        self.assert_figures(self.measure([{'aiTitle': 'LEAK-title'}, *LOOP_REPLIES]), LOOP_SUMS)

    def test_nothing_is_written_and_the_records_are_left_as_they_were(self):
        records, log = self.records(LOOP_REPLIES), self.log(RUN)
        before = records.read_bytes(), log.read_bytes(), sorted(self.folder.rglob('*'))
        self.assert_figures(self.run_script(records, '--log', log), LOOP_SUMS)
        self.assertEqual((records.read_bytes(), log.read_bytes(), sorted(self.folder.rglob('*'))), before)


if __name__ == '__main__':
    unittest.main()
