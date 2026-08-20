import unittest

from tools.import_local_music import (
    PLAYLIST_SPECS,
    canonical_song_key,
    normalized_text,
)


class LocalMusicImportTest(unittest.TestCase):
    def test_playlist_scale_has_ten_named_levels(self):
        self.assertEqual(10, len(PLAYLIST_SPECS))
        self.assertTrue(PLAYLIST_SPECS[0]["name"].startswith("1 -"))
        self.assertIn("alternativo", PLAYLIST_SPECS[4]["name"].casefold())
        self.assertTrue(PLAYLIST_SPECS[-1]["name"].startswith("10 -"))

    def test_normalization_ignores_accents_and_punctuation(self):
        self.assertEqual("legiao urbana", normalized_text("Legião-Urbana"))

    def test_song_identity_collapses_live_and_remastered_versions(self):
        base = {
            "relative_path": "Nirvana/Nevermind/01 Smells Like Teen Spirit.flac",
            "probe": {"artist": "Nirvana", "title": "Smells Like Teen Spirit"},
        }
        live = {
            "relative_path": "Nirvana/Live/01 Smells Like Teen Spirit.mp3",
            "probe": {"artist": "Nirvana", "title": "Smells Like Teen Spirit (Live)"},
        }
        self.assertEqual(canonical_song_key(base), canonical_song_key(live))


if __name__ == "__main__":
    unittest.main()
