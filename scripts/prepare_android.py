#!/usr/bin/env python3
"""Patch the generated Capacitor manifest with an XML parser."""
from pathlib import Path
import xml.etree.ElementTree as ET

manifest = Path("android/app/src/main/AndroidManifest.xml")
android = "http://schemas.android.com/apk/res/android"
ET.register_namespace("android", android)
a = "{" + android + "}"
if not manifest.exists():
    raise SystemExit("AndroidManifest.xml not found; Capacitor project was not generated.")
tree = ET.parse(manifest)
root = tree.getroot()
app = root.find("application")
if app is None:
    raise SystemExit("Android manifest has no application node.")
app.set(a + "label", "NAX AI")
app.set(a + "allowBackup", "false")
for activity in app.findall("activity"):
    if activity.get(a + "name", "").endswith("MainActivity"):
        activity.set(a + "screenOrientation", "portrait")
        activity.set(a + "exported", "true")
permissions = {p.get(a + "name") for p in root.findall("uses-permission")}
for permission in ("android.permission.INTERNET", "android.permission.RECORD_AUDIO", "android.permission.POST_NOTIFICATIONS"):
    if permission not in permissions:
        ET.SubElement(root, "uses-permission", {a + "name": permission})
service = next((s for s in app.findall("service") if s.get(a + "name") == ".NaxAccessibilityService"), None)
if service is None:
    service = ET.SubElement(app, "service")
service.attrib.update({
    a + "name": ".NaxAccessibilityService",
    a + "permission": "android.permission.BIND_ACCESSIBILITY_SERVICE",
    a + "exported": "true",
    a + "label": "NAX AI Accessibility"
})
intent_filter = service.find("intent-filter")
if intent_filter is None:
    intent_filter = ET.SubElement(service, "intent-filter")
action = intent_filter.find("action")
if action is None:
    action = ET.SubElement(intent_filter, "action")
action.set(a + "name", "android.accessibilityservice.AccessibilityService")
metadata = service.find("meta-data")
if metadata is None:
    metadata = ET.SubElement(service, "meta-data")
metadata.set(a + "name", "android.accessibilityservice")
metadata.set(a + "resource", "@xml/nax_accessibility_service")
ET.indent(tree, space="  ")
tree.write(manifest, encoding="utf-8", xml_declaration=True)
print("Android manifest prepared.")

# WorkManager powers user-scheduled, one-time and periodic reminders.
app_gradle = Path("android/app/build.gradle")
if not app_gradle.exists():
    raise SystemExit("Android app Gradle file was not generated.")
gradle_text = app_gradle.read_text(encoding="utf-8")
if "androidx.work:work-runtime" not in gradle_text:
    gradle_text = gradle_text.replace(
        "dependencies {",
        'dependencies {\n    implementation "androidx.work:work-runtime:2.9.1"\n    implementation "androidx.core:core:1.13.1"',
        1
    )
    app_gradle.write_text(gradle_text, encoding="utf-8")
