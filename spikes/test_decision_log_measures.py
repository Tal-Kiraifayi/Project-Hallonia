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

    def test_a_client_connecting_before_attach_is_no_restart(self):
        found = self.measures(self.day('2026-12-08.jsonl', [
            line('client_connected', '09:59:00.000', 0, client={'name': 'claude-code', 'version': '2.1.335'}),
            attached('10:00:00.000'), gone('10:30:00.000')]))
        self.assertEqual(found['restarts'], 0)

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


if __name__ == '__main__':
    unittest.main()
