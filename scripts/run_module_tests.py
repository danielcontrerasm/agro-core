#!/usr/bin/env python3
"""Run the tests of one farm module: Gradle on a disposable PostGIS, frontend unit tests and Chrome walkthroughs."""

import argparse
import fnmatch
import json
import os
import secrets
import signal
import subprocess
import sys

from run_qa_tests import FRONTEND, GRADLE, POSTGIS_IMAGE, ROOT, interrupt, note, postgis, preflight, run_stage

TESTS = ROOT / "src" / "test" / "java" / "com" / "yourco" / "agro"

# The review unit of docs/flujos-qa.md. "tests" are class name patterns and "tasks" are the ID prefixes
# of docs/tareas-pendientes.md.
MODULES = {
    "riego": {
        "code": ["irrigation", "telemetry"],
        "tests": ["Irrigation*", "Telemetry*", "AgriculturalApiTest"],
        "walkthroughs": ["riego"],
        "guides": ["docs/water-management.md"],
        "tasks": ["RIE", "MON"],
    },
    "sanidad": {
        "code": ["inspections", "media"],
        "tests": ["Inspection*", "LegacyObservation*", "Photo*", "TreatmentFollowup*"],
        "walkthroughs": ["plagas"],
        "guides": ["docs/pest-disease-management.md"],
        "tasks": ["SAN"],
    },
    "siembra": {
        "code": ["planting"],
        "tests": ["Planting*"],
        "walkthroughs": ["siembra", "plantas"],
        "guides": ["docs/crop-management-requirements.md"],
        "tasks": ["SIE"],
    },
    "fertilizacion": {
        "code": ["fertilization"],
        "tests": ["Fertilization*"],
        "walkthroughs": ["fertilizacion"],
        "guides": ["docs/fertilization.md"],
        "tasks": ["FER"],
    },
    "cosecha": {
        "code": ["monitoring"],
        "tests": ["Harvest*", "CropMonitoring*"],
        "walkthroughs": ["cosecha"],
        "guides": ["docs/harvest-management.md"],
        "tasks": ["COS"],
    },
    "tareas-prevencion": {
        "code": ["tasks", "preventive"],
        "tests": ["Task*", "Preventive*"],
        "walkthroughs": ["tareas", "prevencion"],
        "guides": ["docs/operations-and-reporting.md", "docs/preventive-management.md"],
        "tasks": ["TAR", "PRE"],
    },
    "administracion": {
        "code": ["inventory", "finances", "workforce"],
        "tests": ["Inventory*", "Finance*", "Workforce*"],
        "walkthroughs": [],
        "guides": ["docs/operations-and-reporting.md"],
        "tasks": ["ADM"],
    },
    "reportes": {
        "code": ["analytics", "events"],
        "tests": ["Analytics*", "BlockSheet*", "Event*", "FarmReport*", "AgriculturalApiTest"],
        "walkthroughs": ["dashboard", "mapas", "reportes"],
        "guides": ["docs/operations-and-reporting.md"],
        "tasks": ["REP", "MON", "TRA"],
    },
    "campos": {
        "code": ["farm", "geo", "catalog"],
        "tests": ["FarmLocation*", "CropCatalog*", "CropNames*", "LocationGeometry*", "GeometryJson*", "AgriculturalApiTest"],
        "walkthroughs": ["campos", "centro-agronomico"],
        "guides": ["docs/crop-management-requirements.md"],
        "tasks": ["FIN"],
    },
    "acceso": {
        "code": ["auth", "config"],
        "tests": ["Auth*", "FarmAccess*", "Membership*", "SecurityConfig*", "SmokeTest", "ValidationConfig*"],
        "walkthroughs": ["acceso", "configuracion"],
        "guides": ["docs/access-and-settings.md", "docs/system-requirements.md"],
        "tasks": ["ACC"],
    },
}


def test_classes():
    return sorted(path.stem for path in TESTS.rglob("*Test.java"))


def matches(name, patterns):
    return any(fnmatch.fnmatchcase(name, pattern) for pattern in patterns)


def describe(name):
    module = MODULES[name]
    return {
        "module": name,
        **module,
        "code": [f"src/main/java/com/yourco/agro/{package}" for package in module["code"]],
        "tests": [test for test in test_classes() if matches(test, module["tests"])],
    }


def unassigned_tests():
    patterns = [pattern for module in MODULES.values() for pattern in module["tests"]]
    return [test for test in test_classes() if not matches(test, patterns)]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("module", choices=MODULES)
    parser.add_argument("--describe", action="store_true", help="Print the code, tests and guides, without running anything")
    parser.add_argument("--skip-browser", action="store_true", help="Leave out the Chrome walkthroughs")
    parser.add_argument("--postgis-image", default=POSTGIS_IMAGE)
    args = parser.parse_args()

    unassigned = unassigned_tests()
    if unassigned:
        note(f"Warning: no module runs {', '.join(unassigned)}. Add them to MODULES in {__file__}.")
    if args.describe:
        note(json.dumps(describe(args.module), indent=2, ensure_ascii=False))
        return 0

    module = MODULES[args.module]
    env = preflight()
    results = {}
    try:
        with postgis(f"agro-module-{args.module}-{secrets.token_hex(4)}", args.postgis_image, env) as test_env:
            selection = [argument for test in describe(args.module)["tests"] for argument in ("--tests", f"*.{test}")]
            run_stage(results, "Module Gradle tests", [*GRADLE, "cleanTest", "test", *selection], cwd=ROOT, env=test_env)
        run_stage(results, "Frontend unit tests", ["npm", "test"], cwd=FRONTEND, env=env)
        if not args.skip_browser:
            for walkthrough in module["walkthroughs"]:
                run_stage(results, f"Chrome walkthrough: {walkthrough}",
                          [sys.executable, "-B", str(ROOT / "scripts" / "run_module_qa.py"), walkthrough,
                           "--headless", "--pause-ms", "0", "--action-ms", "50"], cwd=ROOT, env=os.environ)
    finally:
        note(f"\nModule summary: {args.module}")
        for title, status in results.items():
            note(f"  {'PASS' if status == 0 else f'FAIL ({status})'}  {title}")
    return int(any(results.values()))


if __name__ == "__main__":
    signal.signal(signal.SIGTERM, interrupt)
    try:
        sys.exit(main())
    except KeyboardInterrupt:
        sys.exit("Module run interrupted.")
    except (OSError, RuntimeError, subprocess.CalledProcessError) as error:
        sys.exit(f"Module run failed: {error}")
