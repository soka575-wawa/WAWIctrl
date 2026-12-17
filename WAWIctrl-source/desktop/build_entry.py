"""PyInstaller entry point that imports the application as a package."""
from wawictrl_desktop.__main__ import main

if __name__ == "__main__":
    raise SystemExit(main())
