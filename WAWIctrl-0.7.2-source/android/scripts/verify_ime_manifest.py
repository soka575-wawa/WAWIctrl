#!/usr/bin/env python3
"""Static release guard for WAWIctrl's Android input-method registration."""

from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / "app/src/main/AndroidManifest.xml"
IME_XML = ROOT / "app/src/main/res/xml/controller_keyboard_method.xml"
STRINGS_XML = ROOT / "app/src/main/res/values/strings.xml"
SERVICE_KT = (
    ROOT
    / "app/src/main/java/com/wiwi/wawictrl/android/ControllerKeyboardService.kt"
)


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit(f"IME validation failed: {message}")


def main() -> int:
    for path in (MANIFEST, IME_XML, STRINGS_XML, SERVICE_KT):
        require(path.is_file(), f"missing required file: {path.relative_to(ROOT)}")

    try:
        manifest = ET.parse(MANIFEST).getroot()
        ime_definition = ET.parse(IME_XML).getroot()
        strings = ET.parse(STRINGS_XML).getroot()
    except ET.ParseError as error:
        raise SystemExit(f"IME validation failed: invalid XML: {error}") from error

    application = manifest.find("application")
    require(application is not None, "manifest has no application element")

    services = [
        service
        for service in application.findall("service")
        if service.get(ANDROID_NS + "name") == ".ControllerKeyboardService"
    ]
    require(len(services) == 1, "ControllerKeyboardService must be declared exactly once")

    service = services[0]
    require(
        service.get(ANDROID_NS + "label") == "@string/controller_keyboard_name",
        "IME service must use the WAWIctrl Keyboard label resource",
    )
    keyboard_label = next(
        (item.text for item in strings.findall("string")
         if item.get("name") == "controller_keyboard_name"),
        None,
    )
    require(keyboard_label == "WAWIctrl Keyboard", "keyboard label resource is missing or incorrect")
    require(
        service.get(ANDROID_NS + "permission") == "android.permission.BIND_INPUT_METHOD",
        "IME service must require android.permission.BIND_INPUT_METHOD",
    )
    require(
        service.get(ANDROID_NS + "exported") == "true",
        "IME service must be exported for the Android system to bind it",
    )

    actions = {
        action.get(ANDROID_NS + "name")
        for intent_filter in service.findall("intent-filter")
        for action in intent_filter.findall("action")
    }
    require(
        "android.view.InputMethod" in actions,
        "IME service is missing the android.view.InputMethod intent action",
    )

    metadata = {
        item.get(ANDROID_NS + "name"): item.get(ANDROID_NS + "resource")
        for item in service.findall("meta-data")
    }
    require(
        metadata.get("android.view.im") == "@xml/controller_keyboard_method",
        "IME service is missing its controller_keyboard_method metadata",
    )
    require(
        ime_definition.tag == "input-method",
        "IME metadata resource must have an input-method root element",
    )

    subtype = ime_definition.find("subtype")
    require(subtype is not None, "IME must declare at least one keyboard subtype")
    require(
        subtype.get(ANDROID_NS + "imeSubtypeMode") == "keyboard",
        "IME subtype must identify itself as a keyboard",
    )

    service_source = SERVICE_KT.read_text(encoding="utf-8")
    require(
        re.search(r"class\s+ControllerKeyboardService\s*:\s*InputMethodService", service_source)
        is not None,
        "ControllerKeyboardService must extend InputMethodService",
    )

    print("IME manifest validation passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
