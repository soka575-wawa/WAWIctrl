"""Tests for the optional, verified Windows gamepad-driver setup."""
from __future__ import annotations

import hashlib
import io
import tempfile
import unittest
from pathlib import Path

from wawictrl_desktop.windows_driver import (
    VIGEM_INSTALLER_NAME,
    download_vigem_installer,
    verify_installer_payload,
)


class WindowsDriverSetupTests(unittest.TestCase):
    def test_hash_verification_accepts_expected_payload(self):
        payload = b"official installer test payload"
        digest = hashlib.sha256(payload).hexdigest()
        self.assertEqual(verify_installer_payload(payload, digest), payload)

    def test_hash_verification_rejects_modified_payload(self):
        with self.assertRaisesRegex(RuntimeError, "SHA-256"):
            verify_installer_payload(b"modified installer", "0" * 64)

    def test_hash_verification_rejects_empty_or_oversized_payload(self):
        with self.assertRaises(RuntimeError):
            verify_installer_payload(b"")
        with self.assertRaises(RuntimeError):
            verify_installer_payload(b"x" * (20 * 1024 * 1024 + 1))

    def test_download_caches_only_verified_installer(self):
        payload = b"downloaded installer test payload"
        digest = hashlib.sha256(payload).hexdigest()
        calls = []

        def opener(request, timeout):
            calls.append((request.full_url, timeout))
            return io.BytesIO(payload)

        with tempfile.TemporaryDirectory() as temporary:
            path = download_vigem_installer(
                temporary,
                opener=opener,
                url="https://example.invalid/installer.exe",
                expected_sha256=digest,
            )
            self.assertEqual(path.name, VIGEM_INSTALLER_NAME)
            self.assertEqual(path.read_bytes(), payload)

            cached = download_vigem_installer(
                temporary,
                opener=lambda *_args, **_kwargs: self.fail("cache should be reused"),
                url="https://example.invalid/installer.exe",
                expected_sha256=digest,
            )
            self.assertEqual(cached, path)
            self.assertEqual(len(calls), 1)

    def test_bad_download_is_never_written_to_disk(self):
        payload = b"tampered installer"
        with tempfile.TemporaryDirectory() as temporary:
            with self.assertRaisesRegex(RuntimeError, "SHA-256"):
                download_vigem_installer(
                    temporary,
                    opener=lambda *_args, **_kwargs: io.BytesIO(payload),
                    url="https://example.invalid/installer.exe",
                    expected_sha256="0" * 64,
                )
            self.assertFalse((Path(temporary) / VIGEM_INSTALLER_NAME).exists())


if __name__ == "__main__":
    unittest.main()
