OUTPUT_ARCH(mips)
ENTRY(probe)
SECTIONS {
  . = 0;
  .data : { *(.data*) *(.sdata*) }
  . = 0x1000000;
  .text : { *(.text*) }
  . = 0xff000000;
  .cibylstrtab : { *(.cibylstrtab) }
  /DISCARD/ : { *(.MIPS.abiflags) *(.reginfo) *(.comment) }
}
