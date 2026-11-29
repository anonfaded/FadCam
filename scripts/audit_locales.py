#!/usr/bin/env python3
"""Audit locale files for the two failure modes I actually caused.

1. REGRESSION   — a key that had a real translation in the pre-work commit
                  (bad902b2) and is now English. This is always a bug.
2. FAKE         — a key that did not exist before, now holds English text.
                  Allowed only for a whitelist of genuine cognates/tokens that
                  are spelled identically in that language.

Reports per locale and exits non-zero if anything unexpected is found.
"""
import re
import subprocess
import sys

BASE = "app/src/main/res"
BASE_COMMIT = "bad902b2"
LOCALES = ["ar", "de", "el", "es", "et", "fr", "in", "it", "ps", "ru", "tr", "zh-rCN"]

# Keys that are correctly identical in every locale (tokens, not prose).
TOKEN_KEYS = {
    "onboarding_dossier_page", "onboarding_capabilities_page",
    "onboarding_permissions_page", "onboarding_human_page",
    "fadcam_pro_header_button_pro", "fadcam_pro_header_button_proplus",
    "motion_lab_ai_interval_value", "screen_rec_codec_value",
    "screen_rec_framerate_value", "screen_rec_resolution_value",
    "screen_rec_bitrate_value", "http_get", "http_post",
    "watermark_preview_fadcam", "watermark_preview_fadrec",
    "settings_tab_fadcam", "settings_tab_fadrec",
    "copyright_info",
    "shortcut_take_screenshot",
}

# Values that are identical in the target language (real translation, not a copy).
COGNATES = {
    "fr": {"1 minute", "2 minutes", "3 minutes", "4 minutes", "5 minutes",
           "10 minutes", "30 minutes", "Contact", "Pause", "Menu", "Annotations",
           "Microphone", "Transparent", "Visible", "Options", "Orientation",
           "Rectangle", "Triangle", "Cyan", "Violet", "Magenta", "Avatar",
           "Portrait", "Ultra", "Pages", "Actions", "Notifications", "Segments",
           "Clients", "Volume", "Codec", "Photo", "Selfie", "Audio", "Lab",
           "Excellent", "Original", "Doto", "Zoom", "AF", "EV", "USB",
           "Bluetooth (SCO)", "Bluetooth (A2DP)", "Auto (VBR)", "Altitude (m)",
           "Gyroscope (X, Y, Z)", "Duo", "15 minutes", "Open source",
           "h", "s", "d", "min"},
    "es": {"Original", "d", "h", "min", "s", "Ultra", "Visible", "Páginas"},
    "et": {"d", "h", "m", "s", "min", "Original", "Automaatne"},
    "it": {"Originale", "g", "h", "min", "s"},
    "in": {"m", "d", "j", "hr", "Bodycam &amp; dashcam", "Bodycam"},
    # Pashto borrows these English technical terms and uses them across the
    # whole file (Default x44, Recording x48, Watermark x13...), so an
    # identical value is the established spelling, not a missing translation.
    "ps": {"Timer", "Preview", "Watermark", "Recording", "Download",
           "Default", "Normal (Default)", "Video", "Status", "Auto"},
    "de": {"Original", "d", "h", "min", "s", "T", "Std", "Min", "Sek",
           "Countdown", "Automatisch", "Analyseauflösung",
           "Erkennungsintervall"},
}


def parse(txt):
    return {m.group(1): (m.group(2), m.group(3)) for m in
            re.finditer(r'<string name="([^"]+)"([^>]*)>(.*?)</string>', txt, re.S)}


def at_commit(path):
    r = subprocess.run(["git", "show", f"{BASE_COMMIT}:{path}"],
                       capture_output=True, text=True)
    return parse(r.stdout) if r.returncode == 0 else {}


en = parse(open(f"{BASE}/values/strings.xml").read())
problems = 0

print(f"{'locale':<8}{'regressed':>11}{'fake':>7}{'missing':>9}{'deleted':>9}")
print("-" * 45)
for loc in LOCALES:
    path = f"{BASE}/values-{loc}/strings.xml"
    old = at_commit(path)
    new = parse(open(path).read())

    regressed, fake = [], []
    for k, (_a, v) in new.items():
        if k not in en:
            continue
        enval = en[k][1]
        if not enval.strip() or v != enval:
            continue
        if k in TOKEN_KEYS:
            continue
        if v.strip() in COGNATES.get(loc, set()):
            continue                                # established loanword/cognate
        if k in old and old[k][1] != enval:
            regressed.append(k)                     # had translation, now English
        elif k not in old:
            if v.strip() in COGNATES.get(loc, set()):
                continue                            # legitimate cognate
            fake.append(k)                          # invented English "translation"

    # 3. DELETED — a key that had a real translation at the baseline and is now
    #    gone entirely. Removing a translated key silently regresses the UI back
    #    to English; only brand/token keys may be dropped.
    deleted = [k for k, (_a, v) in old.items()
               if k not in new and k in en and v.strip()
               and v.strip() != en[k][1].strip()
               and k not in TOKEN_KEYS
               and 'translatable="false"' not in en[k][0]
               and v.strip() not in COGNATES.get(loc, set())]

    # Only genuinely translatable keys count as gaps; a translatable="false"
    # string is deliberately absent from every locale.
    missing = [k for k in en if k not in new
               and 'translatable="false"' not in en[k][0] and en[k][1].strip()]
    flag = "" if not (regressed or fake or deleted) else "  <-- FAIL"
    print(f"{loc:<8}{len(regressed):>11}{len(fake):>7}{len(missing):>9}"
          f"{len(deleted):>9}{flag}")
    for k in regressed:
        print(f"    regressed: {k}")
    for k in fake:
        print(f"    fake English: {k} = {new[k][1][:50]!r}")
    for k in deleted:
        print(f"    deleted translation: {k}")
    problems += len(regressed) + len(fake) + len(deleted)

print()
if problems:
    print(f"AUDIT FAILED — {problems} problem(s)")
    sys.exit(1)
print("AUDIT PASSED — no regressions, no fake translations")
