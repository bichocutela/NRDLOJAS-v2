import io
import unittest
from unittest.mock import MagicMock

from PIL import Image

from publish import DOCUMENT, LEGACY, asset_url, run, verify_image

COMMIT = "1" * 40
ENV = {"BANNER_MODE": "validar", "BANNER_PATH": LEGACY, "BANNER_COMMIT": COMMIT}
ACCOUNT = {
    "FIREBASE_BANNER_EMAIL": "only-banner@example.invalid",
    "FIREBASE_BANNER_PASSWORD": "mock",
    "FIREBASE_BANNER_API_KEY": "mock",
}


def mock_response(payload=None, status=200):
    r = MagicMock(status_code=status)
    r.json.return_value = payload
    return r


class BannerTests(unittest.TestCase):
    def setUp(self):
        image = io.BytesIO()
        Image.new("RGB", (48, 16)).save(image, format="PNG")
        self.data = image.getvalue()
        self.url = asset_url(COMMIT, LEGACY)
        self.http = MagicMock()
        download = mock_response()
        download.iter_content.return_value = [self.data]
        self.http.get.return_value.__enter__.return_value = download
        self.env = dict(ENV, **ACCOUNT, BANNER_EXPECTED_SHA256=verify_image(self.data, LEGACY))

    def test_untrusted_paths_and_commits_rejected(self):
        for path in ("https://invalid/evil.png", "../evil.png", "app/secrets.json", ".github/data-jobs/banner-default/assets/../../x.png"):
            with self.subTest(path=path):
                with self.assertRaises(ValueError):
                    asset_url(COMMIT, path)
        with self.assertRaises(ValueError):
            asset_url("main", LEGACY)

    def test_rejects_bad_and_mismatched_images(self):
        for data in (b"broken", self.data[:36]):
            with self.assertRaises(ValueError):
                verify_image(data, LEGACY)
        with self.assertRaises(ValueError):
            verify_image(self.data, "image.webp")

    def test_dry_run_uses_only_public_image(self):
        run(ENV, self.http)
        self.http.get.assert_called_once_with(self.url, stream=True, allow_redirects=False, timeout=(10, 20))
        self.http.post.assert_not_called()
        self.http.patch.assert_not_called()

    def test_wrong_hash_never_authenticates(self):
        with self.assertRaises(ValueError):
            run(dict(self.env, BANNER_MODE="publicar", BANNER_EXPECTED_SHA256="wrong"), self.http)
        self.http.post.assert_not_called()
        self.http.patch.assert_not_called()

    def test_cannot_use_master_or_admin(self):
        for email in ("mestre@nrdlojas.com", "ADMIN@nrdlojas.com", ""):
            with self.assertRaises(ValueError):
                run(dict(self.env, BANNER_MODE="publicar", FIREBASE_BANNER_EMAIL=email), self.http)
        self.http.post.assert_not_called()
        self.http.patch.assert_not_called()

    def live(self, before, patch_status=200, after=None):
        self.http.get.side_effect = [self.http.get.return_value, mock_response(before), mock_response(after)]
        self.http.post.return_value = mock_response({"idToken": "fake-token"})
        self.http.patch.return_value = mock_response({}, status=patch_status)
        run(dict(self.env, BANNER_MODE="publicar"), self.http)

    def test_write_only_banner_with_version_precondition_and_readback(self):
        self.live({"updateTime": "revisao-de-teste"}, after={"fields": {"bannerUrl": {"stringValue": self.url}}})
        self.http.patch.assert_called_once_with(
            DOCUMENT, headers={"Authorization": "Bearer fake-token"},
            params={"updateMask.fieldPaths": "bannerUrl", "currentDocument.updateTime": "revisao-de-teste"},
            json={"fields": {"bannerUrl": {"stringValue": self.url}}},
            allow_redirects=False, timeout=(10, 20))
        self.assertEqual(self.http.get.call_count, 3)

    def test_does_not_replay_same_url(self):
        self.live({"fields": {"bannerUrl": {"stringValue": self.url}}})
        self.http.patch.assert_not_called()

    def test_version_conflict_does_not_retry(self):
        with self.assertRaisesRegex(ValueError, "HTTP 409"):
            self.live({"updateTime": "revisao-de-teste"}, patch_status=409)
        self.http.patch.assert_called_once()
        self.assertEqual(self.http.get.call_count, 2)

    def test_no_write_without_update_time(self):
        with self.assertRaises(ValueError):
            self.live({})
        self.http.patch.assert_not_called()


if __name__ == "__main__":
    unittest.main()
