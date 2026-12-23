"""Builds the mod's models and bakes their textures.

    blender -b -P tools/models/build.py -- [MODEL ...]

Run from the repository root; with no names, builds everything. BAKE_SAMPLES sets the quality.
"""
import importlib
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
MODULES = ["desk", "rigging", "cameras", "handheld", "stage", "screens"]


def main():
    wanted = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    known = {}
    for module in MODULES:
        known.update(importlib.import_module(module).MODELS)
    for name in wanted or known:
        known[name]()


main()
