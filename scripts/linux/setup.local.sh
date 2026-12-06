# JTests' own externals, sourced by scripts/linux/setup.sh once the devkit's are deployed (fetch, stamp, $ext, $node,
# $force at hand): Playwright's driver, unpacked from the jar externals.conf names (PLAYWRIGHT_DRIVER), and the
# Chromium it drives, installed by that driver with the project's own Node.js — both under external/playwright, never
# in ~/.cache, so that the project uses nothing of the machine's. The program finds them there (PlaywrightInstallation).

playwright_dir=$ext/playwright

if [ -f "$playwright_dir/package/cli.js" ] && deployed_from playwright "$PLAYWRIGHT_DRIVER" && ! $force; then
  echo "== $playwright_dir/package present"
else
  playwright_jar=$(fetch "$PLAYWRIGHT_DRIVER") || exit 1
  rm -rf "${playwright_dir:?}/package" "$ext/playwright-unzip"
  unzip -q "$playwright_jar" 'driver/package/*' -d "$ext/playwright-unzip"
  mkdir -p "$playwright_dir"
  mv "$ext/playwright-unzip/driver/package" "$playwright_dir/package"
  rm -rf "${ext:?}/playwright-unzip"
  stamp playwright "$PLAYWRIGHT_DRIVER"
  echo "== $playwright_dir/package deployed"
fi

# Chromium alone, of the revision this driver expects: the driver's own install, which skips what is already there
PLAYWRIGHT_BROWSERS_PATH="$playwright_dir/browsers" "$ext/node/$node" "$playwright_dir/package/cli.js" install chromium || exit 1
echo "== $playwright_dir/browsers ready"
