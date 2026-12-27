"""Application entry point."""

from __future__ import annotations

import sys

from PySide6.QtWidgets import QApplication

from .window import MainWindow


def main() -> int:
    smoke_test = "--smoke-test" in sys.argv[1:]
    if smoke_test:
        sys.argv.remove("--smoke-test")

    app = QApplication(sys.argv)
    platform_name = "Windows" if sys.platform == "win32" else "Linux"
    app.setApplicationName(f"WAWIctrl for {platform_name}")
    app.setOrganizationName("WAWIctrl")
    window = MainWindow()
    window.show()

    if smoke_test:
        # CI verifies the packaged Qt application can create and close its
        # real main window without entering the normal interactive event loop.
        app.processEvents()
        window.close()
        app.processEvents()
        return 0

    return app.exec()


if __name__ == "__main__":
    raise SystemExit(main())
