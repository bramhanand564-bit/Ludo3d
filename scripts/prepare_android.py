#!/usr/bin/env python3
"""Patch the generated Capacitor manifest with an XML parser."""
from pathlib import Path
import xml.etree.ElementTree as ET
import re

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


# LiteRT-LM provides the optional on-device Qwen3 text model.
root_gradle = Path("android/build.gradle")
if not root_gradle.exists():
    raise SystemExit("Android root Gradle file was not generated.")
root_text = root_gradle.read_text(encoding="utf-8")
root_text = re.sub(r"com\\.android\\.tools\\.build:gradle:[^'\\\"]+", "com.android.tools.build:gradle:8.13.2", root_text)
if "kotlin-gradle-plugin" not in root_text:
    match = re.search(r"classpath\\s+['\\\"]com\\.android\\.tools\\.build:gradle:[^'\\\"]+['\\\"]", root_text)
    if not match:
        raise SystemExit("Could not locate Android Gradle plugin classpath.")
    root_text = root_text[:match.end()] + "\\n        classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.0'" + root_text[match.end():]
root_text = re.sub(r"minSdkVersion\\s*=\\s*\\d+", "minSdkVersion = 24", root_text)
root_text = re.sub(r"compileSdkVersion\\s*=\\s*\\d+", "compileSdkVersion = 35", root_text)
root_gradle.write_text(root_text, encoding="utf-8")

app_gradle = Path("android/app/build.gradle")
gradle_text = app_gradle.read_text(encoding="utf-8")
if "kotlin-android" not in gradle_text and "org.jetbrains.kotlin.android" not in gradle_text:
    marker = "apply plugin: 'com.android.application'"
    if marker in gradle_text:
        gradle_text = gradle_text.replace(marker, marker + "\\napply plugin: 'kotlin-android'", 1)
    else:
        raise SystemExit("Could not add the Kotlin Android plugin to app/build.gradle.")
if "litertlm-android" not in gradle_text:
    dependency = '    implementation "com.google.ai.edge.litertlm:litertlm-android:0.20.1"'
    if "dependencies {" not in gradle_text:
        raise SystemExit("Android app Gradle file has no dependencies block.")
    gradle_text = gradle_text.replace("dependencies {", "dependencies {\\n" + dependency, 1)
gradle_text = re.sub(r"minSdkVersion\\s+\\d+", "minSdkVersion 24", gradle_text)
app_gradle.write_text(gradle_text, encoding="utf-8")

wrapper = Path("android/gradle/wrapper/gradle-wrapper.properties")
if not wrapper.exists():
    raise SystemExit("Gradle wrapper properties were not generated.")
wrapper_text = wrapper.read_text(encoding="utf-8")
wrapper_text, changed = re.subn(r"gradle-[0-9.]+-(?:all|bin)\\.zip", "gradle-8.13-bin.zip", wrapper_text)
if changed == 0:
    raise SystemExit("Could not update the Android Gradle wrapper version.")
wrapper.write_text(wrapper_text, encoding="utf-8")
