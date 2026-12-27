#!/bin/sh
# Rebuild the small class from C. Only this optional step needs Cibyl/MIPS.
set -eu
cd "$(dirname "$0")"
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
: "${CIBYL_TRANSLATOR:=xcibyl-translator}"
: "${CLANG:=clang-19}"
: "${LLD:=ld.lld-19}"
: "${JASMIN_CP:=/usr/share/java/jasmin-sable.jar:/usr/share/java/cup.jar}"
mkdir -p "$dir/out/pb"
"$CLANG" --target=mips-unknown-elf -march=mips1 -mabi=32 -fno-pic -mno-abicalls -ffreestanding -gdwarf-2 -O2 -c probe.c -o "$dir/probe.o"
"$LLD" -m elf32btsmip --emit-relocs -T probe.ld -o "$dir/probe.elf" "$dir/probe.o"
# A zero-length syscall catalogue for a pure function.
dd if=/dev/zero of="$dir/empty.db" count=1 bs=64 2>/dev/null
"$CIBYL_TRANSLATOR" config:package_name=pb,prune_unused_functions=0 "$dir/out" "$dir/probe.elf" "$dir/empty.db"
java -cp "$JASMIN_CP" jasmin.Main -d "$dir" "$dir/out/pb/Cibyl.j"
cp "$dir/out/pb/Cibyl.j" .
cp "$dir/pb/Cibyl.class" .
