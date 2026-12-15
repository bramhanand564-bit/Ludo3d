#!/usr/bin/env python3
"""Patch the generated Capacitor Android project for NAX native modules."""
from pathlib import Path
import re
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
for permission in (
    "android.permission.INTERNET",
    "android.permission.RECORD_AUDIO",
    "android.permission.POST_NOTIFICATIONS",
):
    if permission not in permissions:
        ET.SubElement(root, "uses-permission", {a + "name": permission})
service = next(
    (item for item in app.findall("service")
     if item.get(a + "name") == ".NaxAccessibilityService"),
    None,
)
if service is None:
    service = ET.SubElement(app, "service")
service.attrib.update({
    a + "name": ".NaxAccessibilityService",
    a + "permission": "android.permission.BIND_ACCESSIBILITY_SERVICE",
    a + "exported": "true",
    a + "label": "NAX AI Accessibility",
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

# Existing native notification and secure storage libraries.
app_gradle = Path("android/app/build.gradle")
if not app_gradle.exists():
    raise SystemExit("Android app Gradle file was not generated.")
app_text = app_gradle.read_text(encoding="utf-8")
if "androidx.work:work-runtime" not in app_text:
    app_text = app_text.replace(
        "dependencies {",
        'dependencies {\n    implementation "androidx.work:work-runtime:2.9.1"\n'
        '    implementation "androidx.core:core:1.13.1"',
        1,
    )

# Prefer Google's public Maven Central mirror before central to avoid CI HTTP 429s.
# Keep google() and the standard central repository as fallbacks.
mirror = 'maven { url "https://maven-central.storage-download.googleapis.com/maven2/" }'
for gradle_file in (
    Path("android/build.gradle"),
    Path("android/app/build.gradle"),
    Path("android/settings.gradle"),
):
    if gradle_file.exists():
        gradle_source = gradle_file.read_text(encoding="utf-8")
        if mirror not in gradle_source and "mavenCentral()" in gradle_source:
            gradle_source = gradle_source.replace(
                "mavenCentral()", mirror + "\\n        mavenCentral()"
            )
            gradle_file.write_text(gradle_source, encoding="utf-8")

# LiteRT-LM Kotlin runtime. Keep the large model out of the APK.
root_gradle = Path("android/build.gradle")
if not root_gradle.exists():
    raise SystemExit("Android root Gradle file was not generated.")
root_text = root_gradle.read_text(encoding="utf-8")
agp_pattern = r"com\.android\.tools\.build:gradle:[^'\"]+"
root_text, agp_count = re.subn(
    agp_pattern, "com.android.tools.build:gradle:8.13.2", root_text, count=1
)
if agp_count == 0:
    raise SystemExit("Could not locate the Android Gradle plugin classpath.")
if "kotlin-gradle-plugin" not in root_text:
    root_text, count = re.subn(
        r"(dependencies\s*\{)",
        r"\1\n        classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.0'",
        root_text,
        count=1,
    )
    if count == 0:
        raise SystemExit("Could not add Kotlin Gradle plugin to root build.gradle.")
root_gradle.write_text(root_text, encoding="utf-8")

if "kotlin-android" not in app_text and "org.jetbrains.kotlin.android" not in app_text:
    marker = "apply plugin: 'com.android.application'"
    if marker not in app_text:
        raise SystemExit("Could not locate the Android application plugin.")
    app_text = app_text.replace(
        marker, marker + "\napply plugin: 'kotlin-android'", 1
    )
if "litertlm-android" not in app_text:
    dependency = '    implementation "com.google.ai.edge.litertlm:litertlm-android:0.20.1"'
    if "dependencies {" not in app_text:
        raise SystemExit("Android app build.gradle has no dependencies block.")
    app_text = app_text.replace(
        "dependencies {", "dependencies {\n" + dependency, 1
    )
app_gradle.write_text(app_text, encoding="utf-8")

# LiteRT-LM requires Android API 24+. Capacitor keeps SDK values in variables.gradle.
variables_gradle = Path("android/variables.gradle")
if not variables_gradle.exists():
    raise SystemExit("Capacitor variables.gradle was not generated.")
variables_text = variables_gradle.read_text(encoding="utf-8")
variables_text, min_count = re.subn(
    r"(minSdkVersion\s*=\s*)\d+", r"\g<1>24", variables_text, count=1
)
if min_count == 0:
    raise SystemExit("Could not set minSdkVersion in variables.gradle.")
variables_text, compile_count = re.subn(
    r"(compileSdkVersion\s*=\s*)\d+", r"\g<1>35", variables_text, count=1
)
if compile_count == 0:
    raise SystemExit("Could not set compileSdkVersion in variables.gradle.")
variables_gradle.write_text(variables_text, encoding="utf-8")

# Align Java and Kotlin bytecode targets.
if "KotlinCompile" not in app_text:
    app_text += (
        "\n\ntasks.withType(org.jetbrains.kotlin.gradle.tasks.KotlinCompile).configureEach {\n"
        "    kotlinOptions { jvmTarget = '17' }\n"
        "}\n"
    )
app_gradle.write_text(app_text, encoding="utf-8")

wrapper = Path("android/gradle/wrapper/gradle-wrapper.properties")
if not wrapper.exists():
    raise SystemExit("Gradle wrapper properties were not generated.")
wrapper_text = wrapper.read_text(encoding="utf-8")
wrapper_text, wrapper_count = re.subn(
    r"gradle-[0-9.]+-(?:all|bin)\.zip",
    "gradle-8.13-bin.zip",
    wrapper_text,
    count=1,
)
if wrapper_count == 0:
    raise SystemExit("Could not update the Gradle wrapper distribution URL.")
wrapper.write_text(wrapper_text, encoding="utf-8")
print("Android build configured for LiteRT-LM and Kotlin.")
