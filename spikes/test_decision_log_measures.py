"""Tests for decision_log_measures: each measure of the loop contract's section 10 on small logs written here, with the
expected values worked out by hand in each test's comment; and a bad line stopping the script with its file and line.

    python test_decision_log_measures.py
"""

import json
import pathlib
import subprocess
import sys
import tempfile
import unittest
from datetime import datetime, timedelta, timezone

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import decision_log_measures as measures_script  # noqa: E402  (the path line above has to come first)

SCRIPT = pathlib.Path(__file__).parent / 'decision_log_measures.py'
OWNER = 'owner-a'
SNAPSHOT = {'companion': {'name': 'Ranger', 'state': 'alive'}, 'owner': {'dead': False, 'asleep': False}}


def at(clock):
    """'HH:MM:SS.mmm' on 2026-12-08, or 'D HH:MM:SS.mmm' with D the day of December."""
    day = 8
    if ' ' in clock:
        day, clock = clock.split(' ')
    return f'2026-12-{int(day):02d}T{clock}Z'


def line(line_kind, clock, tier, companion=OWNER, **fields):
    record = {'t': at(clock), 'line': line_kind, 'companion': companion, 'tier': tier}
    record.update(fields)
    return record


def attached(clock, companion=OWNER):
    return line('attached', clock, 'ai', companion, client={'name': 'claude-code', 'version': '2.1.335'})


def gone(clock, why='no_call'):
    return line('gone', clock, 'ai', why=why)


def request(clock, event_id):
    return line('event_made', clock, 'owner', event_id=event_id, kind='request', version=0, snapshot=SNAPSHOT,
                words={'text': 'come here', 'from': 'owner', 'cut': False})


def order(clock, event_id, word='follow'):
    return line('order_received', clock, 'ai', event_id=event_id, word=word, kind=None, count=None, outcome='done',
                effects=[], version=1, model='claude-haiku-5-5')


def ended(clock, companion=OWNER, why='left'):
    return line('companion_ended', clock, 0, companion, why=why)


def moment(clock):
    return datetime.strptime(at(clock), '%Y-%m-%dT%H:%M:%S.%f%z').astimezone(timezone.utc)


class LogTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.folder = pathlib.Path(self.temporary.name)

    def tearDown(self):
        self.temporary.cleanup()

    def day(self, name, records):
        path = self.folder / name
        path.write_text(''.join(json.dumps(record) + '\n' for record in records), encoding='utf-8')
        return path

    def measures(self, *days):
        return measures_script.measures(measures_script.read_lines(days))

    def run_script(self, *paths):
        return subprocess.run([sys.executable, str(SCRIPT), *map(str, paths)], capture_output=True, text=True)


class HoursAndTimesTest(LogTest):
    def test_one_stretch_two_requests(self):
        # Attached 10:00:00 to gone 10:10:00: 600 s, 1/6 hour. Requests answered in 15 s and 30 s: median 22.5, the
        # ninetieth percentile by nearest rank is place ceil(1.8) = 2, 30 s; longest 30 s. 2 decisions, 12 an hour.
        # The only break is the gone at the stretch's end, so the longest unbroken session is the whole 600 s.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), request('10:00:10.000', '1-1'), order('10:00:25.000', '1-1'),
            request('10:01:00.000', '1-2'), order('10:01:30.000', '1-2'), gone('10:10:00.000')]))
        self.assertAlmostEqual(found['hours_of_play'], 600 / 3600)
        self.assertEqual(found['answer_times']['count'], 2)
        self.assertEqual(found['answer_times']['median'], 22.5)
        self.assertEqual(found['answer_times']['ninetieth'], 30.0)
        self.assertEqual(found['answer_times']['longest'], 30.0)
        self.assertEqual(found['answer_times']['over_120'], [])
        self.assertEqual(found['decisions'], 2)
        self.assertAlmostEqual(found['decisions_per_hour'], 12.0)
        self.assertEqual(found['longest_session'], (timedelta(seconds=600), moment('10:00:00.000'), moment('10:10:00.000')))
        self.assertEqual(found['breaks'], [(moment('10:10:00.000'), 'gone', 'no_call')])
        self.assertEqual(found['restarts'], 0)

    def test_the_ninetieth_percentile_is_the_nearest_rank(self):
        # Ten requests answered in 1 to 10 seconds: place ceil(0.9 * 10) = 9, so 9 s; an interpolated reading gives 9.1.
        records = [attached('10:00:00.000')]
        for n in range(1, 11):
            records += [request(f'10:{n:02d}:00.000', f'1-{n}'), order(f'10:{n:02d}:{n:02d}.000', f'1-{n}')]
        found = self.measures(self.day('2026-12-08.jsonl', records))
        self.assertEqual(found['answer_times']['ninetieth'], 9.0)
        self.assertEqual(found['answer_times']['median'], 5.5)

    def test_a_stretch_open_at_the_end_of_the_log_ends_at_the_last_line(self):
        # Attached 10:00:00, no gone; the last line is at 10:30:00: half an hour.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), request('10:30:00.000', '1-1')]))
        self.assertAlmostEqual(found['hours_of_play'], 0.5)

    def test_another_companions_end_does_not_end_the_stretch(self):
        # Attached for owner-a 10:00 to owner-a's end 10:20; owner-b's end at 10:05 is not owner-a's: 20 minutes.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), ended('10:05:00.000', companion='owner-b'), ended('10:20:00.000')]))
        self.assertAlmostEqual(found['hours_of_play'], 20 / 60)


class BreaksTest(LogTest):
    def test_an_order_exactly_120_seconds_after_is_no_break(self):
        # Made 10:01:00.000, answered 10:03:00.000: exactly 120 s, within the limit. Only the gone breaks.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), request('10:01:00.000', '1-1'), order('10:03:00.000', '1-1'), gone('10:10:00.000')]))
        self.assertEqual([kind for _, kind, _ in found['breaks']], ['gone'])
        self.assertEqual(found['answer_times']['over_120'], [])
        self.assertEqual(found['longest_session'][0], timedelta(minutes=10))

    def test_an_order_a_millisecond_past_120_seconds_is_a_break_when_the_120_seconds_run_out(self):
        # Made 10:01:00.000, answered 10:03:00.001: 120.001 s. The break is at 10:03:00.000. Sessions: 10:00:00 to
        # 10:03:00 (180 s) and 10:03:00 to 10:10:00 (420 s); the longest is 420 s.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), request('10:01:00.000', '1-1'), order('10:03:00.001', '1-1'), gone('10:10:00.000')]))
        self.assertEqual(found['breaks'][0], (moment('10:03:00.000'), 'request_unanswered', '1-1'))
        self.assertEqual(found['answer_times']['over_120'], [('1-1', 120.001)])
        self.assertEqual(found['longest_session'], (timedelta(seconds=420), moment('10:03:00.000'), moment('10:10:00.000')))

    def test_a_request_never_answered_is_a_break(self):
        # Made 10:01:00, never answered: a break at 10:03:00; it is not among the times.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), request('10:01:00.000', '1-1'), gone('10:10:00.000')]))
        self.assertEqual(found['breaks'][0], (moment('10:03:00.000'), 'request_unanswered', '1-1'))
        self.assertEqual(found['answer_times']['count'], 0)

    def test_a_request_dropped_by_a_typed_order_is_no_break(self):
        # Made 10:01:00; the owner typed hold at 10:01:30, which dropped it (N11). No break but the gone. The typed order
        # is the owner's tier.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), request('10:01:00.000', '1-1'),
            line('order_typed', '10:01:30.000', 'owner', word='hold', outcome='done', version=1),
            line('event_dropped', '10:01:30.000', 0, event_id='1-1', why='typed_order'), gone('10:10:00.000')]))
        self.assertEqual([kind for _, kind, _ in found['breaks']], ['gone'])
        self.assertEqual(found['tiers']['owner'], 2)

    def test_a_request_dropped_otherwise_is_a_break(self):
        # The same request dropped because the queue was full: lost, so a break at 10:03:00.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), request('10:01:00.000', '1-1'),
            line('event_dropped', '10:01:30.000', 0, event_id='1-1', why='queue_full'), gone('10:10:00.000')]))
        self.assertEqual(found['breaks'][0][1:], ('request_unanswered', '1-1'))

    def test_a_gone_inside_the_log_breaks_and_a_new_attach_is_a_restart(self):
        # 10:00 to the gone at 10:05 (5 minutes), attached again at 10:06 (a restart) to the end at 10:20 (14 minutes):
        # 19 minutes of play; the longest session 14 minutes, from 10:06; breaks: the gone, then the restart.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), gone('10:05:00.000', why='stop'), attached('10:06:00.000'), ended('10:20:00.000')]))
        self.assertAlmostEqual(found['hours_of_play'], 19 / 60)
        self.assertEqual(found['restarts'], 1)
        self.assertEqual(found['breaks'], [(moment('10:05:00.000'), 'gone', 'stop'),
                                           (moment('10:06:00.000'), 'restart', 'attached after gone')])
        self.assertEqual(found['longest_session'], (timedelta(minutes=14), moment('10:06:00.000'), moment('10:20:00.000')))

    def test_a_client_reconnecting_while_attached_is_a_restart_and_a_break(self):
        # Attached 10:00 to 10:30; the app connects again at 10:10: sessions of 10 and 20 minutes.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'),
            line('client_connected', '10:10:00.000', 0, client={'name': 'claude-code', 'version': '2.1.335'}),
            gone('10:30:00.000')]))
        self.assertEqual(found['restarts'], 1)
        self.assertEqual(found['longest_session'][0], timedelta(minutes=20))

    def test_a_client_reconnecting_while_attached_with_no_companion_yet_is_a_restart(self):
        # The contract's section 10: a client_connected line while attached. Attached naming no companion at 10:00, so
        # no stretch of play has begun; the app connects again at 10:01; the companion is made at 10:05; gone at 10:10.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000', companion=None),
            line('client_connected', '10:01:00.000', 0, None, client={'name': 'claude-code', 'version': '2.1.335'}),
            made('10:05:00.000'), gone('10:10:00.000')]))
        self.assertEqual(found['restarts'], 1)

    def test_a_client_connecting_before_attach_is_no_restart(self):
        found = self.measures(self.day('2026-12-08.jsonl', [
            line('client_connected', '09:59:00.000', 0, client={'name': 'claude-code', 'version': '2.1.335'}),
            attached('10:00:00.000'), gone('10:30:00.000')]))
        self.assertEqual(found['restarts'], 0)

    def test_a_client_connecting_in_the_same_millisecond_as_its_attach_is_no_restart(self):
        # The game's times are cut to milliseconds: the app's first connect and its first attach can carry the same
        # time. The connect comes first in the log, before any AI is attached: no restart, one session of 10 minutes.
        found = self.measures(self.day('2026-12-08.jsonl', [
            line('client_connected', '10:00:01.000', 0, client={'name': 'claude-code', 'version': '2.1.335'}),
            attached('10:00:01.000'), gone('10:10:01.000')]))
        self.assertEqual(found['restarts'], 0)
        self.assertEqual(found['longest_session'][0], timedelta(minutes=10))

    def test_the_first_connect_after_a_server_stop_is_no_restart(self):
        # The stop is recorded by its companion_ended line; the app's next connect is the new run's first: 0 restarts.
        found = self.measures(self.day('2026-12-08.jsonl', [
            made('10:00:00.000'), attached('10:00:01.000'), ended('10:05:00.000', why='server_stop'),
            line('client_connected', '10:06:00.000', 0, client={'name': 'claude-code', 'version': '2.1.335'}),
            made('10:06:00.000'), attached('10:06:01.000'), gone('10:10:00.000')]))
        self.assertEqual(found['restarts'], 0)

    def test_a_reconnect_with_no_end_line_after_a_crash_is_a_restart(self):
        # A crash leaves no gone and no end line; the app's reconnect is the only sign of it in the log: 1 restart.
        found = self.measures(self.day('2026-12-08.jsonl', [
            made('10:00:00.000'), attached('10:00:01.000'),
            line('client_connected', '10:06:00.000', 0, client={'name': 'claude-code', 'version': '2.1.335'}),
            gone('10:10:00.000')]))
        self.assertEqual(found['restarts'], 1)

    def test_a_session_across_midnight_in_two_files(self):
        # 2026-12-08 23:50:00 to 2026-12-09 00:10:00: 20 minutes, one session; the request made 23:59:30 is answered
        # 00:00:10, in 40 s. The files are given newest first and read in date order.
        first = self.day('2026-12-08.jsonl', [attached('23:50:00.000'), request('23:59:30.000', '1-1')])
        second = self.day('2026-12-09.jsonl', [order('9 00:00:10.000', '1-1'), gone('9 00:10:00.000')])
        found = self.measures(second, first)
        self.assertAlmostEqual(found['hours_of_play'], 20 / 60)
        self.assertEqual(found['answer_times']['longest'], 40.0)
        self.assertEqual(found['longest_session'], (timedelta(minutes=20), moment('23:50:00.000'), moment('9 00:10:00.000')))


class CountsTest(LogTest):
    def test_tiers_escalations_and_completed_goals(self):
        # Attached 10:00 to 10:30, half an hour. Two table rows (tier 1), a goal finished at its count and a timer
        # (event_made, tier 1: two escalations, four an hour), a request (owner), an order typed (owner), two orders
        # received (ai). Tiers: 0: 0, 1: 4, ai: 2, owner: 2. One completed goal (N12); the goal that ended for a full pack
        # is not one, and is a third escalation: three escalations, six an hour.
        goal = dict(kind='goal_finished', version=0, snapshot=SNAPSHOT, errand='gather wood', reason='done', tally='8 logs')
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'),
            line('table_row', '10:01:00.000', 1, row='1', decision='obey_now'),
            line('table_row', '10:02:00.000', 1, row='4', decision='start_next'),
            line('event_made', '10:03:00.000', 1, event_id='1-1', reason_code='count_reached', **goal),
            line('event_made', '10:03:30.000', 1, event_id='1-2', reason_code='pack_full', **goal),
            line('event_made', '10:04:00.000', 1, event_id='1-3', kind='timer', version=0, snapshot=SNAPSHOT),
            request('10:05:00.000', '1-4'), order('10:05:10.000', '1-4'), order('10:05:20.000', '1-1'),
            line('order_typed', '10:06:00.000', 'owner', word='hold', outcome='done', version=2),
            gone('10:30:00.000')]))
        self.assertEqual(found['tiers'], {0: 0, 1: 5, 'ai': 2, 'owner': 2})
        self.assertEqual(found['escalations'], 3)
        self.assertAlmostEqual(found['escalations_per_hour'], 6.0)
        self.assertEqual(found['completed_goals'], 1)

    def test_a_returned_event_is_tier_0_and_no_escalation(self):
        # The game makes a `returned` event itself when a put-away companion comes back (loop contract, section 5): its
        # event_made line is tier 0, counts as tier 0 and is no escalation. Tier 1 for it is refused.
        returned = dict(kind='returned', version=1, snapshot=SNAPSHOT, left_because='ai_app_silent', jobs_dropped=True)
        path = self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), line('event_made', '10:01:00.000', 0, event_id='1-1', **returned),
            gone('10:30:00.000')])
        result = self.run_script(path)
        self.assertEqual(result.returncode, 0, result.stderr)
        found = self.measures(path)
        self.assertEqual(found['tiers'][0], 1)
        self.assertEqual(found['escalations'], 0)
        wrong = self.run_script(self.day('2026-12-09.jsonl', [
            attached('10:00:00.000'), line('event_made', '10:01:00.000', 1, event_id='1-1', **returned),
            gone('10:30:00.000')]))
        self.assertEqual(wrong.returncode, 2)

    def test_completed_goals_are_gathers_that_reached_their_count(self):
        # N12: a completed goal is a gather that reached its count. A finished craft and a finished smelt carry
        # count_reached too and are not; a finished gather of wood and one of crops (both started by the gather order)
        # are: 2.
        def finished(clock, event_id, errand):
            return line('event_made', clock, 1, event_id=event_id, kind='goal_finished', version=0, snapshot=SNAPSHOT,
                        errand=errand, reason_code='count_reached', reason='done', tally='4')
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'),
            finished('10:01:00.000', '1-1', 'craft 4 oak_planks'), finished('10:02:00.000', '1-2', 'smelt 8 iron_ore'),
            finished('10:03:00.000', '1-3', 'gather wood'), finished('10:04:00.000', '1-4', 'gather crops'),
            gone('10:30:00.000')]))
        self.assertEqual(found['completed_goals'], 2)
        self.assertEqual(found['goals_not_counted'], [])

    def test_a_goal_of_an_errand_not_known_is_not_counted_and_is_printed(self):
        # An errand reached its count whose name is neither a gather's nor a craft's or a smelt's form (a renamed or a
        # new errand): not a completed goal, and the report names it and where it is, so no goal goes silently.
        path = self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'),
            line('event_made', '10:01:00.000', 1, event_id='1-1', kind='goal_finished', version=0, snapshot=SNAPSHOT,
                 errand='gather stone', reason_code='count_reached', reason='done', tally='4'),
            gone('10:30:00.000')])
        found = self.measures(path)
        self.assertEqual(found['completed_goals'], 0)
        self.assertEqual(found['goals_not_counted'], [('gather stone', f'{path}:2')])
        result = self.run_script(path)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn(f'not counted as a completed goal: "gather stone" at {path}:2', result.stdout)

    def test_a_finished_craft_or_smelt_prints_nothing_about_goals(self):
        path = self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'),
            line('event_made', '10:01:00.000', 1, event_id='1-1', kind='goal_finished', version=0, snapshot=SNAPSHOT,
                 errand='craft 4 oak_planks', reason_code='count_reached', reason='done', tally='4'),
            line('event_made', '10:02:00.000', 1, event_id='1-2', kind='goal_finished', version=0, snapshot=SNAPSHOT,
                 errand='smelt iron_ore', reason_code='count_reached', reason='done', tally='8'),
            gone('10:30:00.000')])
        result = self.run_script(path)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertNotIn('not counted as a completed goal', result.stdout)
        self.assertIn('Completed goals (N12): 0', result.stdout)

    def test_the_report_names_what_cannot_be_counted(self):
        path = self.day('2026-12-08.jsonl', [attached('10:00:00.000'), gone('10:30:00.000')])
        result = self.run_script(path)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn('Tiers 2 and 3 cannot be told apart', result.stdout)
        self.assertIn('rows 1, 2, 4, 14', result.stdout)
        self.assertIn('Hours of play: 0.5000', result.stdout)

    def test_a_log_with_no_attached_time_has_no_hours(self):
        result = self.run_script(self.day('2026-12-08.jsonl', [line('companion_made', '10:00:00.000', 0, why='joined')]))
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn('Decisions: 0; per hour of play: no hours of play', result.stdout)


class BadLineTest(LogTest):
    def test_text_that_is_not_json_stops_with_file_and_line(self):
        path = self.folder / '2026-12-08.jsonl'
        path.write_text(json.dumps(attached('10:00:00.000')) + '\n{"t": \n', encoding='utf-8')
        result = self.run_script(path)
        self.assertEqual(result.returncode, 2)
        self.assertIn(f'{path}:2: not JSON', result.stderr)
        self.assertEqual(result.stdout, '')

    def test_a_line_missing_a_field_of_its_kind_stops_with_file_and_line(self):
        bad = order('10:00:20.000', '1-1')
        del bad['model']
        path = self.day('2026-12-08.jsonl', [attached('10:00:00.000'), request('10:00:10.000', '1-1'), bad, gone('10:01:00.000')])
        result = self.run_script(path)
        self.assertEqual(result.returncode, 2)
        self.assertIn(f'{path}:3: a order_received line with no model', result.stderr)
        self.assertEqual(result.stdout, '')

    def test_a_line_missing_a_field_every_line_has_stops(self):
        bad = attached('10:00:00.000')
        del bad['tier']
        result = self.run_script(self.day('2026-12-08.jsonl', [bad]))
        self.assertEqual(result.returncode, 2)
        self.assertIn(':1: no tier', result.stderr)

    def test_an_event_made_missing_its_kinds_field_stops(self):
        bad = request('10:00:10.000', '1-1')
        del bad['words']
        result = self.run_script(self.day('2026-12-08.jsonl', [bad]))
        self.assertEqual(result.returncode, 2)
        self.assertIn(':1: a event_made line with no words', result.stderr)

    def test_a_goal_finished_with_no_errand_stops_with_file_and_line(self):
        bad = line('event_made', '10:01:00.000', 1, event_id='1-1', kind='goal_finished', version=0, snapshot=SNAPSHOT,
                   reason_code='count_reached', reason='done', tally='4')
        path = self.day('2026-12-08.jsonl', [attached('10:00:00.000'), bad])
        result = self.run_script(path)
        self.assertEqual(result.returncode, 2)
        self.assertIn(f'{path}:2: a event_made line with no errand', result.stderr)
        self.assertEqual(result.stdout, '')

    def test_a_goal_finished_whose_errand_is_not_text_stops_with_file_and_line(self):
        for errand in (None, 7):
            with self.subTest(errand=errand):
                bad = line('event_made', '10:01:00.000', 1, event_id='1-1', kind='goal_finished', version=0,
                           snapshot=SNAPSHOT, errand=errand, reason_code='count_reached', reason='done', tally='4')
                path = self.day('2026-12-08.jsonl', [attached('10:00:00.000'), bad])
                result = self.run_script(path)
                self.assertEqual(result.returncode, 2, result.stderr)
                self.assertIn(f'{path}:2: errand is not text: {errand!r}', result.stderr)
                self.assertEqual(result.stdout, '')

    def test_an_event_kind_or_a_busy_tool_that_is_not_text_stops_with_file_and_line(self):
        # A list or an object cannot be looked up among the kinds or the tools: the line cannot be read.
        for value in ([], {}):
            with self.subTest(field='kind', value=value):
                bad = request('10:00:10.000', '1-1') | {'kind': value}
                path = self.day('2026-12-08.jsonl', [attached('10:00:00.000'), bad])
                result = self.run_script(path)
                self.assertEqual(result.returncode, 2, result.stderr)
                self.assertIn(f'{path}:2: event_made of an unknown kind {value!r}', result.stderr)
                self.assertEqual(result.stdout, '')
            with self.subTest(field='tool', value=value):
                bad = line('server_busy', '10:00:10.000', 0, tool=value)
                path = self.day('2026-12-08.jsonl', [attached('10:00:00.000'), bad])
                result = self.run_script(path)
                self.assertEqual(result.returncode, 2, result.stderr)
                self.assertIn(f'{path}:2: server_busy for an unknown tool {value!r}', result.stderr)
                self.assertEqual(result.stdout, '')

    def test_a_companion_that_is_neither_text_nor_null_stops_with_file_and_line(self):
        # The contract's section 5: companion is the owner's player ID, or null on a line about no single companion.
        # The script keys its companions by it.
        for value in ([], {}, 7):
            with self.subTest(value=value):
                path = self.day('2026-12-08.jsonl', [attached('10:00:00.000'), made('10:00:01.000', companion=value)])
                result = self.run_script(path)
                self.assertEqual(result.returncode, 2, result.stderr)
                self.assertIn(f'{path}:2: companion is neither text nor null: {value!r}', result.stderr)
                self.assertEqual(result.stdout, '')

    def test_a_request_whose_event_id_is_not_text_stops_with_file_and_line(self):
        # The game makes every event's id as text, and the script keys the requests by it.
        for value in ([], {}, 7):
            with self.subTest(value=value):
                bad = request('10:00:10.000', '1-1') | {'event_id': value}
                path = self.day('2026-12-08.jsonl', [attached('10:00:00.000'), bad])
                result = self.run_script(path)
                self.assertEqual(result.returncode, 2, result.stderr)
                self.assertIn(f'{path}:2: event_id is not text: {value!r}', result.stderr)
                self.assertEqual(result.stdout, '')

    def test_an_order_whose_event_id_is_not_text_answers_no_request(self):
        # An order_received line writes the event_id as the AI sent it (the contract's section 5); the loop refused
        # such an order as an unknown event. It is a decision and answers no request: the request made 10:00:10 is
        # unanswered when its 120 s run out, at 10:02:10.
        for value in ([], {}, 7):
            with self.subTest(value=value):
                path = self.day('2026-12-08.jsonl', [attached('10:00:00.000'), request('10:00:10.000', '1-1'),
                                                     order('10:00:20.000', value), gone('10:05:00.000')])
                result = self.run_script(path)
                self.assertEqual(result.returncode, 0, result.stderr)
                found = self.measures(path)
                self.assertEqual(found['decisions'], 1)
                self.assertEqual(found['answer_times']['count'], 0)
                self.assertEqual(found['breaks'][0], (moment('10:02:10.000'), 'request_unanswered', '1-1'))

    def test_a_line_kind_the_contract_does_not_list_stops(self):
        result = self.run_script(self.day('2026-12-08.jsonl', [line('made_up', '10:00:00.000', 0)]))
        self.assertEqual(result.returncode, 2)
        self.assertIn(':1: "made_up" is not a line kind', result.stderr)

    def test_a_time_not_in_the_contracts_form_stops(self):
        bad = attached('10:00:00.000')
        bad['t'] = '2026-12-08 10:00'
        result = self.run_script(self.day('2026-12-08.jsonl', [bad]))
        self.assertEqual(result.returncode, 2)
        self.assertIn(':1: t ', result.stderr)

    def test_a_time_that_cannot_be_turned_to_utc_stops(self):
        # It parses, but a minute past the last moment the calendar holds in UTC: an unreadable line, not a traceback.
        bad = attached('10:00:00.000')
        bad['t'] = '9999-12-31T23:59:59.999-05:00'
        result = self.run_script(self.day('2026-12-08.jsonl', [bad]))
        self.assertEqual(result.returncode, 2, result.stderr)
        self.assertIn(':1: t ', result.stderr)
        self.assertNotIn('Traceback', result.stderr)

    def test_a_line_that_is_not_utf_8_stops_with_file_and_line(self):
        path = self.folder / '2026-12-08.jsonl'
        path.write_bytes(json.dumps(attached('10:00:00.000')).encode('utf-8') + b'\n' + b'{"t": "\xff"}\n')
        result = self.run_script(path)
        self.assertEqual(result.returncode, 2, result.stderr)
        self.assertIn(f'{path}:2: not UTF-8', result.stderr)
        self.assertEqual(result.stdout, '')



def made(clock, companion=OWNER, why='joined'):
    return line('companion_made', clock, 0, companion, why=why)


def dropped(clock, event_id, why):
    return line('event_dropped', clock, 0, event_id=event_id, why=why)


STEP_STATUS = 3


class BackwardTimeTest(LogTest):
    def test_an_order_timed_before_its_request_is_a_step_reported_first_and_in_no_count(self):
        # Attached 10:00:00; request 1-1 at 10:01:00; its order at 10:00:30, line 3; gone 10:10:00. One step back, at line
        # 3, of 30.000 s. The request's time is -30 s: in no count, listed. Hours of play: 600 s.
        path = self.day('2026-12-08.jsonl', [attached('10:00:00.000'), request('10:01:00.000', '1-1'),
                                             order('10:00:30.000', '1-1'), gone('10:10:00.000')])
        result = self.run_script(path)
        self.assertEqual(result.returncode, STEP_STATUS, result.stderr)
        first = result.stdout.splitlines()[0]
        self.assertEqual(first, f'time goes back at {path}:3 by 30.000 s')
        found = self.measures(path)
        self.assertEqual(found['answer_times']['count'], 0)
        self.assertEqual(found['answer_times']['before_made'], [('1-1', f'{path}:3', -30.0)])
        self.assertAlmostEqual(found['hours_of_play'], 600 / 3600)
        self.assertIn(f'1-1 answered at {path}:3, 30.000 s before it was made', result.stdout)

    def test_a_step_across_two_files_is_reported_with_the_second_files_line(self):
        first = self.day('2026-12-08.jsonl', [attached('23:59:00.000'), request('23:59:50.000', '1-1')])
        second = self.day('2026-12-09.jsonl', [line('event_dropped', '23:59:40.000', 0, event_id='1-1', why='queue_full'),
                                               gone('9 00:10:00.000')])
        result = self.run_script(first, second)
        self.assertEqual(result.returncode, STEP_STATUS)
        self.assertIn(f'time goes back at {second}:1 by 10.000 s', result.stdout.splitlines()[0])

    def test_a_line_whose_date_is_not_its_files_date_is_reported_and_given_the_status(self):
        path = self.day('2026-12-09.jsonl', [attached('10:00:00.000'), gone('10:10:00.000')])
        result = self.run_script(path)
        self.assertEqual(result.returncode, STEP_STATUS)
        self.assertEqual(result.stdout.splitlines()[0], f'date is not the file\'s at {path}:1: 2026-12-08')

    def test_an_open_stretch_ends_at_the_latest_time_not_the_last_lines(self):
        # Attached 10:00; a request at 10:30; a line stepped back to 10:20 last. The stretch ends at 10:30: 1800 s.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), request('10:30:00.000', '1-1'), dropped('10:20:00.000', '1-1', 'queue_full')]))
        self.assertAlmostEqual(found['hours_of_play'], 0.5)

    def test_a_stretch_that_ends_before_it_starts_is_in_no_count_and_listed(self):
        path = self.day('2026-12-08.jsonl', [attached('10:00:00.000'), gone('09:59:00.000')])
        found = self.measures(path)
        self.assertEqual(found['hours_of_play'], 0)
        self.assertEqual(found['stretches_before_start'], [(f'{path}:2', -60.0)])


class RestartOnTheSameDayTest(LogTest):
    RUN_1 = [made('10:00:00.000'), attached('10:00:05.000'), request('10:01:00.000', '1-1'), order('10:01:20.000', '1-1'),
             request('10:03:00.000', '1-2')]
    RUN_1_END = [ended('10:06:00.000', why='server_stop')]
    RUN_2 = [made('11:00:00.000'), attached('11:00:10.000'),
             line('order_received', '11:00:30.000', 'ai', event_id='1-2', word='hold', kind=None, count=None,
                  outcome='refused_unknown_event', effects=[], version=0, model='m'),
             request('11:01:00.000', '1-1'), order('11:01:45.000', '1-1'), request('11:05:00.000', '1-2'),
             order('11:05:30.000', '1-2'), gone('11:30:00.000', why='stop')]

    def test_two_runs_in_one_file_never_merge_two_requests(self):
        # Answer times 20, 30, 45: median 30, ninetieth 45 (place ceil(2.7) = 3), longest 45. Decisions 4, the refusal
        # among them. Stretches 10:00:05 to 10:06:00 (355 s) and 11:00:10 to 11:30:00 (1790 s). Breaks: run 1's 1-2
        # unanswered at 10:05:00, and the gone at 11:30:00; the refusal at 11:00:30 answers nothing of run 1.
        path = self.day('2026-12-08.jsonl', self.RUN_1 + self.RUN_1_END + self.RUN_2)
        found = self.measures(path)
        times = found['answer_times']
        self.assertEqual((times['count'], times['median'], times['ninetieth'], times['longest'], times['over_120']),
                         (3, 30.0, 45.0, 45.0, []))
        self.assertEqual(found['decisions'], 4)
        self.assertAlmostEqual(found['hours_of_play'], 2145 / 3600)
        self.assertEqual(found['breaks'], [(moment('10:05:00.000'), 'request_unanswered', '1-2'),
                                           (moment('11:30:00.000'), 'gone', 'stop')])
        self.assertEqual(found['longest_session'][0], timedelta(seconds=1790))
        result = self.run_script(path)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn(f'a new run of the loop assumed at {path}:10', result.stdout)
        self.assertIn(f'a new run of the loop assumed at {path}:12', result.stdout)

    def test_a_crash_ends_the_first_stretch_at_its_last_line(self):
        # The same without the 10:06:00 line: the first stretch ends at its last line, 10:03:00: 175 s.
        found = self.measures(self.day('2026-12-08.jsonl', self.RUN_1 + self.RUN_2))
        self.assertAlmostEqual(found['hours_of_play'], (175 + 1790) / 3600)
        self.assertEqual(found['answer_times']['count'], 3)


class DroppedRequestsTest(LogTest):
    def test_a_request_dropped_because_the_ai_went_is_no_break(self):
        # Request 10:00:10; the AI goes at 10:00:30 and drops it; attached again 10:01:00 to 10:05:00. The gone is the
        # break; no request_unanswered at 10:02:10.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), request('10:00:10.000', '1-1'), gone('10:00:30.000'),
            dropped('10:00:30.000', '1-1', 'ai_gone'), attached('10:01:00.000'), gone('10:05:00.000')]))
        self.assertEqual([kind for _, kind, _ in found['breaks']], ['gone', 'restart', 'gone'])

    def test_a_request_dropped_because_the_companion_ended_is_no_break(self):
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), request('10:00:10.000', '1-1'), ended('10:00:30.000', why='fresh'),
            dropped('10:00:30.000', '1-1', 'companion_ended'), made('10:00:30.000', why='fresh'), gone('10:05:00.000')]))
        self.assertEqual([kind for _, kind, _ in found['breaks']], ['gone'])

    def test_a_typed_drop_after_the_120_seconds_does_not_undo_the_break(self):
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), request('10:01:00.000', '1-1'),
            dropped('10:03:30.000', '1-1', 'typed_order'), gone('10:10:00.000')]))
        self.assertEqual(found['breaks'][0], (moment('10:03:00.000'), 'request_unanswered', '1-1'))

    def test_a_request_dropped_at_a_server_stop_stays_with_its_run(self):
        # Request 10:00:10; the server stops at 10:00:30, and its end drops the request: the companion_ended line, then
        # its drop (the contract's order). The loop attaches again at 10:01:05, within the request's 120 s. The drop
        # belongs to the run that ended, so no request_unanswered at 10:02:10: the only break is the gone at 10:05:00.
        found = self.measures(self.day('2026-12-08.jsonl', [
            made('10:00:00.000'), attached('10:00:01.000'), request('10:00:10.000', '1-1'),
            ended('10:00:30.000', why='server_stop'), dropped('10:00:30.000', '1-1', 'companion_ended'),
            made('10:01:00.000'), attached('10:01:05.000'), gone('10:05:00.000')]))
        self.assertEqual([kind for _, kind, _ in found['breaks']], ['gone'])

    def test_a_typed_drop_within_the_120_seconds_is_no_break(self):
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), request('10:01:00.000', '1-1'),
            dropped('10:02:30.000', '1-1', 'typed_order'), gone('10:10:00.000')]))
        self.assertEqual([kind for _, kind, _ in found['breaks']], ['gone'])


class CompanionExistsTest(LogTest):
    def test_fresh_starts_the_stretch_again_at_the_next_companion_made(self):
        # Attached 10:00; fresh at 10:10 (ended, then made); a request answered at 10:20; gone 10:30: 600 + 1200 s.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000'), ended('10:10:00.000', why='fresh'), made('10:10:00.000', why='fresh'),
            request('10:19:50.000', '1-1'), order('10:20:00.000', '1-1'), gone('10:30:00.000')]))
        self.assertAlmostEqual(found['hours_of_play'], 1800 / 3600)

    def test_an_attached_with_no_companion_counts_nothing_until_one_is_made(self):
        # Attached naming no companion at 10:00; made at 10:05; gone at 10:10: 300 s.
        found = self.measures(self.day('2026-12-08.jsonl', [
            attached('10:00:00.000', companion=None), made('10:05:00.000'), gone('10:10:00.000')]))
        self.assertAlmostEqual(found['hours_of_play'], 300 / 3600)


class StrictLinesTest(LogTest):
    def test_a_line_field_that_is_not_text_stops(self):
        bad = attached('10:00:00.000')
        bad['line'] = ['attached']
        result = self.run_script(self.day('2026-12-08.jsonl', [bad]))
        self.assertEqual(result.returncode, 2)
        self.assertIn(':1: line is not text', result.stderr)

    def test_a_tier_not_its_kinds_stops(self):
        for tier in (1, 'owner', 'teir', True, 0.0):
            with self.subTest(tier=tier):
                result = self.run_script(self.day('2026-12-08.jsonl', [line('table_row', '10:00:00.000', 1, row='1',
                                                                            decision='obey_now'),
                                                                       attached('10:00:01.000') | {'tier': tier}]))
                self.assertEqual(result.returncode, 2)
                self.assertIn(':2: tier', result.stderr)

    def test_true_is_not_tier_1(self):
        result = self.run_script(self.day('2026-12-08.jsonl', [line('table_row', '10:00:00.000', True, row='1',
                                                                    decision='obey_now')]))
        self.assertEqual(result.returncode, 2)
        self.assertIn(':1: tier', result.stderr)

    def test_server_busy_lines_are_counted_by_tool_and_all_ten_tier_0_kinds_are_counted(self):
        # Contract section 6: each server_busy answer writes one line: give_order twice, wait_for_event once, get_status
        # none. Section 5 names ten tier 0 kinds: companion_made, companion_ended, client_connected, wait_replaced,
        # event_dropped, server_busy, job_ended, companion_died, companion_returned, error. One each but for 3
        # server_busy = 12. attached, gone and the request are not tier 0 and add nothing; dropping any one kind from
        # the rule gives 11 or fewer. A job that ended is no completed goal: that is counted from goal_finished.
        place = {'world': 'world', 'x': 1, 'y': 64, 'z': -3}
        days = [made('09:59:00.000'),
                line('client_connected', '09:59:30.000', 0, None, client={'name': 'claude-code', 'version': '2.1.335'}),
                attached('10:00:00.000'),
                line('server_busy', '10:00:10.000', 0, tool='give_order', event_id='1-1', word='follow'),
                line('server_busy', '10:00:11.000', 0, tool='give_order', event_id='1-1', word='follow'),
                line('server_busy', '10:00:12.000', 0, tool='wait_for_event', event_id='1-2'),
                line('wait_replaced', '10:00:13.000', 0),
                request('10:00:14.000', '1-3'), dropped('10:00:15.000', '1-3', 'queue_full'),
                line('job_ended', '10:20:00.000', 0, errand='gather wood', reason_code='count_reached', reason='',
                     tally='8 logs'),
                line('companion_died', '10:21:00.000', 0, at=place, cause=None, by=None, job=None),
                line('companion_returned', '10:21:05.000', 0, at=place),
                line('error', '10:22:00.000', 0, code='body-refused'),
                gone('10:30:00.000'), ended('10:31:00.000')]
        path = self.day('2026-12-08.jsonl', days)
        found = self.measures(path)
        self.assertIn('server_busy', found, 'the measures must carry the server busy count')
        self.assertEqual(found['server_busy'], {'count': 3, 'give_order': 2, 'wait_for_event': 1, 'get_status': 0})
        self.assertEqual(found['tiers'][0], 12)
        self.assertEqual(found['completed_goals'], 0)
        result = self.run_script(path)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn('Server busy answers: 3 (give_order: 2, wait_for_event: 1, get_status: 0)', result.stdout)

    def test_a_log_with_no_server_busy_line_prints_none(self):
        path = self.day('2026-12-08.jsonl', [attached('10:00:00.000'), gone('10:30:00.000')])
        found = self.measures(path)
        self.assertIn('server_busy', found, 'the measures must carry the server busy count')
        self.assertEqual(found['server_busy']['count'], 0)
        self.assertIn('Server busy answers: 0 (give_order: 0, wait_for_event: 0, get_status: 0)',
                      self.run_script(path).stdout)

    def test_the_report_says_what_the_tier_shares_are(self):
        result = self.run_script(self.day('2026-12-08.jsonl', [attached('10:00:00.000'), gone('10:30:00.000')]))
        self.assertNotIn('Tier 0 cannot be counted', result.stdout)
        self.assertIn('Tier 0 is counted from the companion_made, companion_ended, client_connected, wait_replaced, '
                      'event_dropped, server_busy, job_ended, companion_died, companion_returned and error lines '
                      '(loop contract, section 5).', result.stdout)
        self.assertIn('The shares are of lines, so one decision can appear at two tiers', result.stdout)


class FixtureTest(LogTest):
    """A day file the game wrote: the lines of `decision_log_request_answered_by_an_order`'s companion, from a full run
    of the checks (2026-12-09), one request answered by an order. Values worked out by hand from its eight lines."""
    FIXTURE = pathlib.Path(__file__).parent / 'fixtures' / 'request_answered_by_an_order' / '2026-12-09.jsonl'

    def test_the_games_own_lines_give_the_hand_worked_measures(self):
        # Attached 05:13:40.230 to companion_ended (server_stop) 05:13:40.403: 0.173 s. The request made .242 is answered
        # .244: 0.002 s. One decision; no break (its 120 s run out after the stretch); tiers 1: 1 (the table_row), ai: 1,
        # owner: 1 (the request); no escalation, no completed goal, no restart, no step.
        result = self.run_script(self.FIXTURE)
        self.assertEqual(result.returncode, 0, result.stderr)
        found = self.measures(self.FIXTURE)
        self.assertAlmostEqual(found['hours_of_play'], 0.173 / 3600)
        times = found['answer_times']
        self.assertEqual((times['count'], times['median'], times['longest']), (1, 0.002, 0.002))
        self.assertEqual(found['decisions'], 1)
        self.assertEqual(found['breaks'], [])
        self.assertEqual(found['longest_session'][0], timedelta(milliseconds=173))
        # Tier 0: the fixture's companion_made, client_connected and companion_ended lines: 3.
        self.assertEqual(found['tiers'], {0: 3, 1: 1, 'ai': 1, 'owner': 1})
        self.assertEqual((found['escalations'], found['completed_goals'], found['restarts']), (0, 0, 0))


if __name__ == '__main__':
    unittest.main()
