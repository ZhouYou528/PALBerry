.class public pb/Cibyl
.super java/lang/Object

.method public <init>()V
	aload_0
	invokenonvirtual java/lang/Object.<init>()V
	return
.end method

.method public static start(IIIII)I
.limit stack 5
.limit locals 11
; local  5 is register at
; local  6 is register v0
; local 10 is register v1
; local  1 is register a0
; local  2 is register a1
; local  3 is register a2
; local  4 is register a3
; local  0 is register sp
; local  7 is register s8
; local  9 is register ra
; local  8 is register mem
	iconst_0
	istore 5
	iconst_0
	istore 6
	iconst_0
	istore 10
	iconst_0
	istore 7
	iconst_0
	istore 9
	getstatic pb/CRunTime/memory [I
	astore 8
__CIBYL_javamethod_begin:
; --- basic block ---
; 0x01000000: 0x1000000: addiu sp, sp, -8
	iinc 0 -8
; 0x01000004: 0x1000004: sw    ra, 4(sp)
; 0x01000008: 0x1000008: sw    s8, 0(sp)
	aload 8
	iload_0
	iconst_2
	iushr
	iload 7
	iastore
; 0x0100000c: 0x100000c: or    s8, sp, zero
	iload_0
	iconst_0
	ior
	istore 7
; 0x01000010: 0x1000010: beq   a1, zero, 0x100003c sll   zero, zero, 0
	iload_2
	ifeq L_100003c
; --- basic block ---
L_1000018:
; 0x01000018: 0x1000018: sll   at, a0, 13
	iload_1
	bipush 13
	ishl
	istore 5
; 0x0100001c: 0x100001c: xor   at, at, a0
	iload 5
	iload_1
	ixor
	istore 5
; 0x01000020: 0x1000020: srl   v0, at, 17
	iload 5
	bipush 17
	iushr
	istore 6
; 0x01000024: 0x1000024: xor   at, v0, at
	iload 6
	iload 5
	ixor
	istore 5
; 0x01000028: 0x1000028: sll   v0, at, 5
	iload 5
	iconst_5
	ishl
	istore 6
; 0x0100002c: 0x100002c: xor   at, v0, at
	iload 6
	iload 5
	ixor
	istore 5
; 0x01000030: 0x1000030: addiu a1, a1, -1
	iinc 2 -1
; 0x01000034: 0x1000034: bne   a1, zero, 0x1000018 addiu a0, at, 31161
	iload_2
	iload 5
	sipush 31161
	iadd
	istore_1
	ifne L_1000018
; --- basic block ---
L_100003c:
; 0x0100003c: 0x100003c: or    v0, a0, zero
	iload_1
	iconst_0
	ior
	istore 6
; 0x01000040: 0x1000040: or    sp, s8, zero
	iload 7
	iconst_0
	ior
	istore_0
; 0x01000044: 0x1000044: lw    s8, 0(sp)
	aload 8
	iload_0
	iconst_2
	iushr
	iaload
	istore 7
; 0x01000048: 0x1000048: lw    ra, 4(sp)
; 0x0100004c: 0x100004c: sll   zero, zero, 0
; 0x01000050: 0x1000050: jr    ra addiu sp, sp, 8
	iinc 0 8
	goto __CIBYL_function_return
__CIBYL_exception_handlers:
__CIBYL_function_return:
	iload 10
	putstatic pb/CRunTime/saved_v1 I
	iload 6
	ireturn
.end method ; start(IIIII)I
