# Baritone

`baritone-api-fabric-1.20.0.jar` is the unchanged release file of [Baritone](https://github.com/cabaletta/baritone) for Minecraft 26.3. GSET Macro carries a changed copy inside its jar and uses it through its API to find the way.

**What is changed (25 December 2026):** the line `"fabricloader": ">=0.19.5"` in its `fabric.mod.json` says `">=0.19.3"`. Everything else is the same. The task `baritone` in [`build.gradle`](../../build.gradle) makes the copy.

Baritone is free software under the GNU Lesser General Public License, version 3. The text is in `LICENSE`, and the GNU General Public License it builds on in `COPYING.GPL-3`. Its source is at <https://github.com/cabaletta/baritone/tree/v1.20.0>.

To use another version, put it into your mods folder. Fabric Loader then takes the newer one of the two. It has to be an `api` file, because the `standalone` files hide the names that other mods need.
