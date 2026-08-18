import unittest

from gdrive_music_sync import (
    android_output_name,
    full_playback_test_is_current,
    inventory_compatibility,
    is_audio_candidate,
    needs_android_transcode,
    playback_test_is_current,
    playback_test_matches_source,
    safe_local_name,
    sanitize_filename,
)


class FilenameTests(unittest.TestCase):
    def test_replaces_windows_invalid_characters(self):
        self.assertEqual(sanitize_filename('Artista: Faixa? 01.mp3'), 'Artista_ Faixa_ 01.mp3')

    def test_reserved_windows_name(self):
        self.assertEqual(sanitize_filename('CON.mp3'), '_CON.mp3')

    def test_infers_extension_from_mime(self):
        self.assertEqual(sanitize_filename('Faixa sem extensao', 'audio/mpeg'), 'Faixa sem extensao.mp3')

    def test_collision_gets_drive_id(self):
        used = set()
        first = safe_local_name('Faixa.mp3', 'audio/mpeg', 'aaaaaaaa1234', used)
        second = safe_local_name('faixa.mp3', 'audio/mpeg', 'bbbbbbbb1234', used)
        self.assertEqual(first, 'Faixa.mp3')
        self.assertEqual(second, 'faixa__bbbbbbbb.mp3')


class CandidateTests(unittest.TestCase):
    def test_audio_mime_without_extension_is_rejected(self):
        self.assertFalse(is_audio_candidate({'name': 'sem_extensao', 'mimeType': 'audio/mpeg'}))

    def test_audio_extension_with_generic_mime(self):
        self.assertTrue(is_audio_candidate({'name': 'musica.FLAC', 'mimeType': 'application/octet-stream'}))

    def test_google_shortcut_is_not_downloaded(self):
        self.assertFalse(is_audio_candidate({
            'name': 'atalho.mp3',
            'mimeType': 'application/vnd.google-apps.shortcut',
        }))

    def test_incorrect_audio_mime_is_rejected_by_extension(self):
        self.assertFalse(is_audio_candidate({'name': 'mapa.hgt', 'mimeType': 'audio/aac'}))


class AndroidCompatibilityTests(unittest.TestCase):
    def test_wma_requires_transcode(self):
        self.assertTrue(needs_android_transcode({
            'local_name': 'Faixa.wma',
            'codec': 'wmav2',
        }))

    def test_mp3_is_directly_supported(self):
        self.assertFalse(needs_android_transcode({
            'local_name': 'Faixa.mp3',
            'codec': 'mp3',
        }))

    def test_android_name_is_stable_and_keeps_original_separate(self):
        entry = {'id': '1234567890abcdef', 'local_name': 'Artista - Faixa.wma'}
        self.assertEqual(
            android_output_name(entry),
            'Artista - Faixa__android_12345678.m4a',
        )

    def test_mp3_with_late_decode_error_is_repaired(self):
        entry = {
            'local_name': 'Faixa.mp3',
            'local_md5': 'abc',
            'codec': 'mp3',
            'playback_test': {'status': 'passed'},
            'full_playback_test': {
                'status': 'failed',
                'source_md5': 'abc',
            },
        }
        self.assertTrue(needs_android_transcode(entry))
        self.assertEqual(inventory_compatibility(entry, {'codec': 'mp3'}), 'repair_transcode')

    def test_failed_repair_is_explicitly_blocked(self):
        entry = {
            'local_name': 'Faixa.mp3',
            'local_md5': 'abc',
            'android_source_md5': 'abc',
            'android_error': 'perda excessiva',
            'android_compatible': False,
            'playback_test': {'status': 'passed'},
            'full_playback_test': {'status': 'failed', 'source_md5': 'abc'},
        }
        self.assertEqual(
            inventory_compatibility(entry, {'codec': 'mp3'}),
            'blocked_unrecoverable',
        )


class PlaybackTestTests(unittest.TestCase):
    def test_current_result_requires_same_checksum_and_duration(self):
        entry = {
            'local_md5': 'abc123',
            'playback_test': {
                'status': 'passed',
                'source_md5': 'abc123',
                'seconds_requested': 12,
            },
        }
        self.assertTrue(playback_test_is_current(entry, 12))
        self.assertTrue(playback_test_matches_source(entry, 12))
        self.assertFalse(playback_test_is_current(entry, 13))
        entry['local_md5'] = 'changed'
        self.assertFalse(playback_test_is_current(entry, 12))

    def test_full_result_requires_same_checksum(self):
        entry = {
            'local_md5': 'abc123',
            'full_playback_test': {
                'mode': 'full',
                'status': 'passed',
                'source_md5': 'abc123',
            },
        }
        self.assertTrue(full_playback_test_is_current(entry))
        entry['local_md5'] = 'changed'
        self.assertFalse(full_playback_test_is_current(entry))


if __name__ == '__main__':
    unittest.main()
