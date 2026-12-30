import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

import numpy as np
from PIL import Image

from evaluate import abstention, out_of_fold
from leaves import SIZE, flips, group_duplicates, hide_center, read_photo


class LeavesTest(unittest.TestCase):
    def test_flipped_copies_share_a_group_and_other_leaves_do_not(self):
        rng = np.random.default_rng(1)
        photos = rng.integers(0, 255, (3, 8, 8, 3), dtype=np.uint8)
        photos = np.concatenate([photos, photos[:1, :, ::-1], photos[1:2, ::-1]])
        versions = [version.reshape(len(photos), -1).astype(float) - 127 for version in flips(photos)]
        groups = group_duplicates(versions, 0.99)
        self.assertEqual(groups[0], groups[3])
        self.assertEqual(groups[1], groups[4])
        self.assertEqual(3, len(set(groups)))

    def test_a_group_never_appears_in_training_and_test(self):
        # Cada grupo tiene un descriptor único y una etiqueta al azar: solo se acierta si hay fuga.
        rng = np.random.default_rng(2)
        groups = np.repeat(np.arange(60), 5)
        labels = rng.integers(0, 3, 60)[groups]
        features = np.eye(60)[groups]
        predicted = out_of_fold(features, labels, groups, 2026, 3).argmax(axis=1)
        leaked = out_of_fold(features, labels, np.arange(len(labels)), 2026, 3).argmax(axis=1)
        self.assertLess(np.mean(predicted == labels), 0.6)
        self.assertGreater(np.mean(leaked == labels), 0.95)

    def test_photo_is_rotated_and_resized(self):
        with TemporaryDirectory() as folder:
            path = Path(folder) / "leaf.jpg"
            image = Image.new("RGB", (600, 400), "white")
            image.paste("black", (0, 0, 600, 200))
            exif = image.getexif()
            exif[0x0112] = 3
            image.save(path, exif=exif)
            photo = read_photo(path)
        self.assertEqual((SIZE, SIZE, 3), photo.shape)
        self.assertGreater(photo[20].mean(), 240)
        self.assertLess(photo[-20].mean(), 15)

    def test_hidden_center_keeps_the_border(self):
        hidden = hide_center(np.zeros((1, SIZE, SIZE, 3), np.uint8))
        self.assertEqual(128, hidden[0, SIZE // 2, SIZE // 2, 0])
        self.assertEqual(0, hidden[0, 0].max())

    def test_abstention_counts_only_confident_answers(self):
        result = abstention(np.array([0, 1, 1]), np.array([[0.95, 0.05], [0.6, 0.4], [0.05, 0.95]]), 0.9)
        self.assertAlmostEqual(2 / 3, result["answered"])
        self.assertEqual(1, result["accuracy"])


if __name__ == "__main__":
    unittest.main()
