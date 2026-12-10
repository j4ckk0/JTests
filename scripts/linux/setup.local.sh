# JTests' own externals, sourced by scripts/linux/setup.sh once the devkit's are deployed (fetch, stamp, $ext, $node,
# $force at hand): Playwright's driver, unpacked from the jar externals.conf names (PLAYWRIGHT_DRIVER), and the
# Chromium it drives, installed by that driver with the project's own Node.js — both under external/playwright, never
# in ~/.cache, so that the project uses nothing of the machine's. The program finds them there (PlaywrightInstallation).
# Then what the distributions carry, in external/dist/ (app/pom.xml's dist and dist-model profiles): Node.js for each
# platform, and with --model llama.cpp for each platform and the model.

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

# What the distributions carry, under generic names in external/dist/ (hard links to the downloads): each platform's
# Node.js always; with --model, llama.cpp for each platform, the model and their licences.
dist_dir=$ext/dist
mkdir -p "$dist_dir"
keep() {   # keep <name> <URL>: the download, under that name, unless it is there from that URL already
  if [ -s "$dist_dir/$1" ] && deployed_from "dist-$1" "$2" && ! $force; then echo "== $dist_dir/$1 present"; return 0; fi
  local file
  file=$(fetch "$2") || return 1
  rm -f "$dist_dir/$1"
  ln "$file" "$dist_dir/$1" 2>/dev/null || cp "$file" "$dist_dir/$1"
  stamp "dist-$1" "$2"
  echo "== $dist_dir/$1 deployed"
}
keep node-linux.tar.gz "$NODE_LINUX" || exit 1
keep node-windows.zip "$NODE_WINDOWS" || exit 1

with_model=false
for arg in ${local_args[@]+"${local_args[@]}"}; do
  case "$arg" in --model) with_model=true ;; *) echo "unknown option: $arg (try --force, --model)" >&2; exit 1 ;; esac
done
if $with_model; then
  keep llm-linux.tar.gz "$LLM_LINUX" || exit 1
  keep llm-windows.zip "$LLM_WINDOWS" || exit 1
  # the licences, each under its own name: several are named LICENSE where they come from, which fetch would mix up
  for licence in "llm-LICENSE $LLM_LICENSE" "llm-LICENSE-cpp-httplib $LLM_LICENSE_HTTPLIB" "llm-LICENSE-jsonhpp $LLM_LICENSE_JSON" \
                 "llm-LICENSE-BoringSSL $LLM_LICENSE_BORINGSSL" "model-LICENSE $MODEL_LICENSE"; do
    set -- $licence
    curl -fsSL -o "$dist_dir/$1" "$2" || { echo "download failed: $2" >&2; exit 1; }
  done
  keep model.gguf "$MODEL" || exit 1
  echo "$MODEL_SHA256  $dist_dir/model.gguf" | sha256sum -c --quiet - || { echo "$dist_dir/model.gguf is not the model externals.conf names (MODEL_SHA256)" >&2; rm -f "$dist_dir/model.gguf"; exit 1; }
  echo "== the model checked (SHA-256)"
fi
