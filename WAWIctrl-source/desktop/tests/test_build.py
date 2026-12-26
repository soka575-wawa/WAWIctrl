import unittest

from build import executable_basename


class ExecutableNameTests(unittest.TestCase):
    def test_windows_and_linux_have_stable_platform_names(self):
        self.assertEqual(executable_basename("win32"), "wawictrlforwindows")
        self.assertEqual(executable_basename("linux"), "wawictrlforlinux")

    def test_unsupported_platform_is_rejected(self):
        with self.assertRaisesRegex(ValueError, "Unsupported"):
            executable_basename("darwin")


if __name__ == "__main__":
    unittest.main()
