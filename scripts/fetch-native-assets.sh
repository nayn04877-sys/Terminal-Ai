#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JNI_DIR="$ROOT_DIR/app/src/main/jniLibs"
WORK_DIR="$ROOT_DIR/.native-assets-cache"
TERMUX_MAIN="https://packages.termux.dev/apt/termux-main"

mkdir -p "$WORK_DIR" "$JNI_DIR/arm64-v8a" "$JNI_DIR/armeabi-v7a" "$JNI_DIR/x86_64"

fetch_deb_for_arch() {
  local deb_arch="$1"
  local android_abi="$2"
  local pkg_name="$3"

  echo "[ForgeLab] Resolving $pkg_name for $deb_arch ($android_abi)..."
  local packages_index="$WORK_DIR/Packages-$deb_arch"
  if [[ ! -s "$packages_index" ]]; then
    local compressed_index="$WORK_DIR/Packages-$deb_arch.gz"
    curl -fsSL --retry 3 "$TERMUX_MAIN/dists/stable/main/binary-$deb_arch/Packages.gz" -o "$compressed_index"
    gzip -t "$compressed_index"
    gzip -dc "$compressed_index" > "$packages_index"
    rm -f "$compressed_index"
  fi

  local package_fields
  package_fields="$(awk -v pkg="$pkg_name" '
    BEGIN { RS=""; FS="\n" }
    {
      name = filename = checksum = ""
      for (i = 1; i <= NF; i++) {
        if ($i == "Package: " pkg) name = pkg
        else if ($i ~ /^Filename: /) filename = substr($i, 11)
        else if ($i ~ /^SHA256: /) checksum = substr($i, 9)
      }
      if (name == pkg) {
        print filename "\n" checksum
        exit
      }
    }
  ' "$packages_index")"
  local filename="${package_fields%%$'\n'*}"
  local checksum="${package_fields#*$'\n'}"
  if [[ -z "$filename" || -z "$checksum" || "$filename" == "$checksum" ]]; then
    echo "ERROR: Package $pkg_name or its SHA-256 checksum was not found for $deb_arch" >&2
    return 1
  fi

  local deb_file="$WORK_DIR/$(basename "$filename")"
  if [[ ! -s "$deb_file" ]] || ! printf '%s  %s\n' "$checksum" "$deb_file" | sha256sum --check --status; then
    curl -fsSL --retry 3 "$TERMUX_MAIN/$filename" -o "$deb_file"
  fi
  printf '%s  %s\n' "$checksum" "$deb_file" | sha256sum --check

  local extract_dir="$WORK_DIR/extract-$deb_arch-$pkg_name"
  rm -rf "$extract_dir"
  mkdir -p "$extract_dir"
  dpkg-deb -x "$deb_file" "$extract_dir"

  if [[ "$pkg_name" == "proot" ]]; then
    local proot_file loader_file
    proot_file="$(find "$extract_dir" -type f -name proot -print -quit)"
    loader_file="$(find "$extract_dir" -type f -name loader -print -quit)"
    if [[ -z "$proot_file" || -z "$loader_file" ]]; then
      echo "ERROR: PRoot package lacks its executable or loader for $deb_arch" >&2
      return 1
    fi
    install -m 755 "$proot_file" "$JNI_DIR/$android_abi/libproot.so"
    install -m 755 "$loader_file" "$JNI_DIR/$android_abi/libproot-loader.so"
  elif [[ "$pkg_name" == "libtalloc" ]]; then
    local lib_file
    lib_file="$(find "$extract_dir" \( -type f -o -type l \) -name 'libtalloc.so*' -print -quit)"
    if [[ -z "$lib_file" ]]; then
      echo "ERROR: libtalloc shared library not found for $deb_arch" >&2
      return 1
    fi
    install -m 755 -D "$lib_file" "$JNI_DIR/$android_abi/libtalloc.so.2"
  elif [[ "$pkg_name" == "libandroid-shmem" ]]; then
    local lib_file
    lib_file="$(find "$extract_dir" \( -type f -o -type l \) -name 'libandroid-shmem.so*' -print -quit)"
    if [[ -z "$lib_file" ]]; then
      echo "ERROR: libandroid-shmem shared library not found for $deb_arch" >&2
      return 1
    fi
    install -m 755 -D "$lib_file" "$JNI_DIR/$android_abi/libandroid-shmem.so"
  fi
}

for pair in "aarch64:arm64-v8a" "arm:armeabi-v7a" "x86_64:x86_64"; do
  deb_arch="${pair%%:*}"
  abi="${pair##*:}"
  fetch_deb_for_arch "$deb_arch" "$abi" "proot"
  fetch_deb_for_arch "$deb_arch" "$abi" "libtalloc"
  fetch_deb_for_arch "$deb_arch" "$abi" "libandroid-shmem"
done

for abi in arm64-v8a armeabi-v7a x86_64; do
  for asset in libproot.so libproot-loader.so libtalloc.so.2 libandroid-shmem.so; do
    file="$JNI_DIR/$abi/$asset"
    if [[ ! -s "$file" || ! -x "$file" && "$asset" != "libtalloc.so.2" ]]; then
      echo "ERROR: Missing or unusable native asset: $file" >&2
      exit 1
    fi
  done
done

echo "[ForgeLab] Verified native PRoot assets:"
ls -lh "$JNI_DIR"/arm64-v8a "$JNI_DIR"/armeabi-v7a "$JNI_DIR"/x86_64
