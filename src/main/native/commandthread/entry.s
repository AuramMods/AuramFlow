.text
.globl _glt_entry
.p2align 4
// w16 holds the function id. Only the thread that handed its context to the worker is redirected.
_glt_entry:
 adrp x17,_glt_owner@PAGE
 ldr x17,[x17,_glt_owner@PAGEOFF]
 mrs x9,TPIDRRO_EL0
 and x9,x9,#0xfffffffffffffff8
 cmp x9,x17
 b.eq 1f
 adrp x17,_glt_real@PAGE
 add x17,x17,_glt_real@PAGEOFF
 ldr x16,[x17,w16,uxtw #3]
 br x16
1: stp x29,x30,[sp,#-16]!
 mov x29,sp
 sub sp,sp,#128
 stp x0,x1,[sp]
 stp x2,x3,[sp,#16]
 stp x4,x5,[sp,#32]
 stp x6,x7,[sp,#48]
 stp d0,d1,[sp,#64]
 stp d2,d3,[sp,#80]
 stp d4,d5,[sp,#96]
 stp d6,d7,[sp,#112]
 mov w0,w16
 mov x1,sp
 add x2,x29,#16
 bl _glt_dispatch
 ldr x0,[sp]
 ldr d0,[sp,#64]
 mov sp,x29
 ldp x29,x30,[sp],#16
 ret

.globl _glt_invoke
.p2align 4
// void glt_invoke(void* function, Frame* frame, const void* stack, size_t stackBytes)
_glt_invoke:
 stp x29,x30,[sp,#-32]!
 mov x29,sp
 str x19,[sp,#16]
 mov x19,x1
 mov x16,x0
 sub sp,sp,x3
 mov x9,sp
2: cbz x3,3f
 ldp x10,x11,[x2],#16
 stp x10,x11,[x9],#16
 sub x3,x3,#16
 b 2b
3: ldp d0,d1,[x19,#64]
 ldp d2,d3,[x19,#80]
 ldp d4,d5,[x19,#96]
 ldp d6,d7,[x19,#112]
 ldp x0,x1,[x19]
 ldp x2,x3,[x19,#16]
 ldp x4,x5,[x19,#32]
 ldp x6,x7,[x19,#48]
 blr x16
 str x0,[x19]
 str d0,[x19,#64]
 mov sp,x29
 ldr x19,[sp,#16]
 ldp x29,x30,[sp],#32
 ret
