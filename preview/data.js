window.KUNA_DATA = {
  "binary": {
    "name": "sample.elf",
    "format": "elf",
    "arch": "x86-64",
    "bits": 64,
    "entry": 4198726,
    "segments": 2,
    "sections": 9,
    "symbols": 34,
    "size": 13432,
    "functions": 7,
    "instructions": 146,
    "strings": 3,
    "loops": 3,
    "gotos": 0,
    "total_ms": 21
  },
  "functions": [
    {
      "name": "sys_write",
      "addr": 4198400,
      "signature": "long sys_write(int a0, void *a1, unsigned long a2)",
      "lines": [
        {
          "t": "long sys_write(int a0, void *a1, unsigned long a2)",
          "a": 4198400
        },
        {
          "t": "{",
          "a": 4198400
        },
        {
          "t": "    long v1;",
          "a": 4198415
        },
        {
          "t": "    v1 = syscall(1, a0, a1, a2);",
          "a": 4198431
        },
        {
          "t": "    return v1;",
          "a": 4198441
        },
        {
          "t": "}",
          "a": 4198442
        }
      ],
      "asm": [
        {
          "addr": 4198400,
          "bytes": "55",
          "text": "push %rbp"
        },
        {
          "addr": 4198401,
          "bytes": "48 89 e5",
          "text": "mov %rsp,%rbp"
        },
        {
          "addr": 4198404,
          "bytes": "89 7d ec",
          "text": "mov %edi,-0x14(%rbp)"
        },
        {
          "addr": 4198407,
          "bytes": "48 89 75 e0",
          "text": "mov %rsi,-0x20(%rbp)"
        },
        {
          "addr": 4198411,
          "bytes": "48 89 55 d8",
          "text": "mov %rdx,-0x28(%rbp)"
        },
        {
          "addr": 4198415,
          "bytes": "b8 01 00 00 00",
          "text": "mov $0x1,%eax"
        },
        {
          "addr": 4198420,
          "bytes": "8b 7d ec",
          "text": "mov -0x14(%rbp),%edi"
        },
        {
          "addr": 4198423,
          "bytes": "48 8b 75 e0",
          "text": "mov -0x20(%rbp),%rsi"
        },
        {
          "addr": 4198427,
          "bytes": "48 8b 55 d8",
          "text": "mov -0x28(%rbp),%rdx"
        },
        {
          "addr": 4198431,
          "bytes": "0f 05",
          "text": "syscall"
        },
        {
          "addr": 4198433,
          "bytes": "48 89 45 f8",
          "text": "mov %rax,-0x8(%rbp)"
        },
        {
          "addr": 4198437,
          "bytes": "48 8b 45 f8",
          "text": "mov -0x8(%rbp),%rax"
        },
        {
          "addr": 4198441,
          "bytes": "5d",
          "text": "pop %rbp"
        },
        {
          "addr": 4198442,
          "bytes": "c3",
          "text": "ret"
        }
      ],
      "blocks": [
        {
          "id": 0,
          "start": 4198400,
          "end": 4198431,
          "succ": [],
          "lines": [
            "00401000  push %rbp",
            "00401001  mov %rsp,%rbp",
            "00401004  mov %edi,-0x14(%rbp)",
            "00401007  mov %rsi,-0x20(%rbp)",
            "0040100b  mov %rdx,-0x28(%rbp)",
            "0040100f  mov $0x1,%eax",
            "00401014  mov -0x14(%rbp),%edi",
            "00401017  mov -0x20(%rbp),%rsi",
            "0040101b  mov -0x28(%rbp),%rdx",
            "0040101f  syscall"
          ]
        },
        {
          "id": 1,
          "start": 4198433,
          "end": 4198442,
          "succ": [],
          "lines": [
            "00401021  mov %rax,-0x8(%rbp)",
            "00401025  mov -0x8(%rbp),%rax",
            "00401029  pop %rbp",
            "0040102a  ret"
          ]
        }
      ],
      "blocks_count": 2,
      "insns_count": 14,
      "callers": 2,
      "loops": 0,
      "gotos": 0
    },
    {
      "name": "sys_exit",
      "addr": 4198443,
      "signature": "void sys_exit(int a0)",
      "lines": [
        {
          "t": "void sys_exit(int a0)",
          "a": 4198443
        },
        {
          "t": "{",
          "a": 4198443
        },
        {
          "t": "    syscall(0x3c, a0);",
          "a": 4198460
        },
        {
          "t": "    while (true) {",
          "a": 4198462
        },
        {
          "t": "    }",
          "a": 4198462
        },
        {
          "t": "}",
          "a": 4198462
        }
      ],
      "asm": [
        {
          "addr": 4198443,
          "bytes": "55",
          "text": "push %rbp"
        },
        {
          "addr": 4198444,
          "bytes": "48 89 e5",
          "text": "mov %rsp,%rbp"
        },
        {
          "addr": 4198447,
          "bytes": "89 7d fc",
          "text": "mov %edi,-0x4(%rbp)"
        },
        {
          "addr": 4198450,
          "bytes": "b8 3c 00 00 00",
          "text": "mov $0x3c,%eax"
        },
        {
          "addr": 4198455,
          "bytes": "8b 55 fc",
          "text": "mov -0x4(%rbp),%edx"
        },
        {
          "addr": 4198458,
          "bytes": "89 d7",
          "text": "mov %edx,%edi"
        },
        {
          "addr": 4198460,
          "bytes": "0f 05",
          "text": "syscall"
        },
        {
          "addr": 4198462,
          "bytes": "eb fe",
          "text": "jmp 40103e <sys_exit+0x13>"
        }
      ],
      "blocks": [
        {
          "id": 0,
          "start": 4198443,
          "end": 4198460,
          "succ": [],
          "lines": [
            "0040102b  push %rbp",
            "0040102c  mov %rsp,%rbp",
            "0040102f  mov %edi,-0x4(%rbp)",
            "00401032  mov $0x3c,%eax",
            "00401037  mov -0x4(%rbp),%edx",
            "0040103a  mov %edx,%edi",
            "0040103c  syscall"
          ]
        },
        {
          "id": 1,
          "start": 4198462,
          "end": 4198462,
          "succ": [
            1
          ],
          "lines": [
            "0040103e  jmp 40103e <sys_exit+0x13>"
          ]
        }
      ],
      "blocks_count": 2,
      "insns_count": 8,
      "callers": 0,
      "loops": 1,
      "gotos": 0
    },
    {
      "name": "check_pin",
      "addr": 4198464,
      "signature": "int check_pin(char *a0)",
      "lines": [
        {
          "t": "int check_pin(char *a0)",
          "a": 4198464
        },
        {
          "t": "{",
          "a": 4198464
        },
        {
          "t": "    int v1 = 0;",
          "a": 4198472
        },
        {
          "t": "    int v2 = 0;",
          "a": 4198479
        },
        {
          "t": "    while (*(char *)(a0 + v2) != 0) {",
          "a": 4198530
        },
        {
          "t": "        v1 = v1 + (int)*(char *)(a0 + v2);",
          "a": 4198507
        },
        {
          "t": "        v2 = v2 + 1;",
          "a": 4198510
        },
        {
          "t": "    }",
          "a": 4198532
        },
        {
          "t": "    g_attempts = g_attempts + 1;",
          "a": 4198543
        },
        {
          "t": "    return (int)(v1 == 0x1a2);",
          "a": 4198556
        },
        {
          "t": "}",
          "a": 4198563
        }
      ],
      "asm": [
        {
          "addr": 4198464,
          "bytes": "55",
          "text": "push %rbp"
        },
        {
          "addr": 4198465,
          "bytes": "48 89 e5",
          "text": "mov %rsp,%rbp"
        },
        {
          "addr": 4198468,
          "bytes": "48 89 7d e8",
          "text": "mov %rdi,-0x18(%rbp)"
        },
        {
          "addr": 4198472,
          "bytes": "c7 45 fc 00 00 00 00",
          "text": "movl $0x0,-0x4(%rbp)"
        },
        {
          "addr": 4198479,
          "bytes": "c7 45 f8 00 00 00 00",
          "text": "movl $0x0,-0x8(%rbp)"
        },
        {
          "addr": 4198486,
          "bytes": "eb 1a",
          "text": "jmp 401072 <check_pin+0x32>"
        },
        {
          "addr": 4198488,
          "bytes": "8b 45 f8",
          "text": "mov -0x8(%rbp),%eax"
        },
        {
          "addr": 4198491,
          "bytes": "48 63 d0",
          "text": "movslq %eax,%rdx"
        },
        {
          "addr": 4198494,
          "bytes": "48 8b 45 e8",
          "text": "mov -0x18(%rbp),%rax"
        },
        {
          "addr": 4198498,
          "bytes": "48 01 d0",
          "text": "add %rdx,%rax"
        },
        {
          "addr": 4198501,
          "bytes": "0f b6 00",
          "text": "movzbl (%rax),%eax"
        },
        {
          "addr": 4198504,
          "bytes": "0f be c0",
          "text": "movsbl %al,%eax"
        },
        {
          "addr": 4198507,
          "bytes": "01 45 fc",
          "text": "add %eax,-0x4(%rbp)"
        },
        {
          "addr": 4198510,
          "bytes": "83 45 f8 01",
          "text": "addl $0x1,-0x8(%rbp)"
        },
        {
          "addr": 4198514,
          "bytes": "8b 45 f8",
          "text": "mov -0x8(%rbp),%eax"
        },
        {
          "addr": 4198517,
          "bytes": "48 63 d0",
          "text": "movslq %eax,%rdx"
        },
        {
          "addr": 4198520,
          "bytes": "48 8b 45 e8",
          "text": "mov -0x18(%rbp),%rax"
        },
        {
          "addr": 4198524,
          "bytes": "48 01 d0",
          "text": "add %rdx,%rax"
        },
        {
          "addr": 4198527,
          "bytes": "0f b6 00",
          "text": "movzbl (%rax),%eax"
        },
        {
          "addr": 4198530,
          "bytes": "84 c0",
          "text": "test %al,%al"
        },
        {
          "addr": 4198532,
          "bytes": "75 d2",
          "text": "jne 401058 <check_pin+0x18>"
        },
        {
          "addr": 4198534,
          "bytes": "8b 05 74 1f 00 00",
          "text": "mov 0x1f74(%rip),%eax # 403000 <g_attempts>"
        },
        {
          "addr": 4198540,
          "bytes": "83 c0 01",
          "text": "add $0x1,%eax"
        },
        {
          "addr": 4198543,
          "bytes": "89 05 6b 1f 00 00",
          "text": "mov %eax,0x1f6b(%rip) # 403000 <g_attempts>"
        },
        {
          "addr": 4198549,
          "bytes": "81 7d fc a2 01 00 00",
          "text": "cmpl $0x1a2,-0x4(%rbp)"
        },
        {
          "addr": 4198556,
          "bytes": "0f 94 c0",
          "text": "sete %al"
        },
        {
          "addr": 4198559,
          "bytes": "0f b6 c0",
          "text": "movzbl %al,%eax"
        },
        {
          "addr": 4198562,
          "bytes": "5d",
          "text": "pop %rbp"
        },
        {
          "addr": 4198563,
          "bytes": "c3",
          "text": "ret"
        }
      ],
      "blocks": [
        {
          "id": 0,
          "start": 4198464,
          "end": 4198486,
          "succ": [
            2
          ],
          "lines": [
            "00401040  push %rbp",
            "00401041  mov %rsp,%rbp",
            "00401044  mov %rdi,-0x18(%rbp)",
            "00401048  movl $0x0,-0x4(%rbp)",
            "0040104f  movl $0x0,-0x8(%rbp)",
            "00401056  jmp 401072 <check_pin+0x32>"
          ]
        },
        {
          "id": 1,
          "start": 4198488,
          "end": 4198510,
          "succ": [
            2
          ],
          "lines": [
            "00401058  mov -0x8(%rbp),%eax",
            "0040105b  movslq %eax,%rdx",
            "0040105e  mov -0x18(%rbp),%rax",
            "00401062  add %rdx,%rax",
            "00401065  movzbl (%rax),%eax",
            "00401068  movsbl %al,%eax",
            "0040106b  add %eax,-0x4(%rbp)",
            "0040106e  addl $0x1,-0x8(%rbp)"
          ]
        },
        {
          "id": 2,
          "start": 4198514,
          "end": 4198532,
          "succ": [
            1,
            3
          ],
          "lines": [
            "00401072  mov -0x8(%rbp),%eax",
            "00401075  movslq %eax,%rdx",
            "00401078  mov -0x18(%rbp),%rax",
            "0040107c  add %rdx,%rax",
            "0040107f  movzbl (%rax),%eax",
            "00401082  test %al,%al",
            "00401084  jne 401058 <check_pin+0x18>"
          ]
        },
        {
          "id": 3,
          "start": 4198534,
          "end": 4198563,
          "succ": [],
          "lines": [
            "00401086  mov 0x1f74(%rip),%eax # 403000 <g_attempts>",
            "0040108c  add $0x1,%eax",
            "0040108f  mov %eax,0x1f6b(%rip) # 403000 <g_attempts>",
            "00401095  cmpl $0x1a2,-0x4(%rbp)",
            "0040109c  sete %al",
            "0040109f  movzbl %al,%eax",
            "004010a2  pop %rbp",
            "004010a3  ret"
          ]
        }
      ],
      "blocks_count": 4,
      "insns_count": 29,
      "callers": 1,
      "loops": 1,
      "gotos": 0
    },
    {
      "name": "fib",
      "addr": 4198564,
      "signature": "int fib(int a0)",
      "lines": [
        {
          "t": "int fib(int a0)",
          "a": 4198564
        },
        {
          "t": "{",
          "a": 4198564
        },
        {
          "t": "    int v1;",
          "a": 4198568
        },
        {
          "t": "    if (a0 < 2) {",
          "a": 4198580
        },
        {
          "t": "        v1 = a0;",
          "a": 4198582
        },
        {
          "t": "    } else {",
          "a": 4198587
        },
        {
          "t": "        v1 = fib(a0 - 1) + fib(a0 - 2);",
          "a": 4198615
        },
        {
          "t": "    }",
          "a": 4198617
        },
        {
          "t": "    return v1;",
          "a": 4198621
        },
        {
          "t": "}",
          "a": 4198622
        }
      ],
      "asm": [
        {
          "addr": 4198564,
          "bytes": "55",
          "text": "push %rbp"
        },
        {
          "addr": 4198565,
          "bytes": "48 89 e5",
          "text": "mov %rsp,%rbp"
        },
        {
          "addr": 4198568,
          "bytes": "53",
          "text": "push %rbx"
        },
        {
          "addr": 4198569,
          "bytes": "48 83 ec 18",
          "text": "sub $0x18,%rsp"
        },
        {
          "addr": 4198573,
          "bytes": "89 7d ec",
          "text": "mov %edi,-0x14(%rbp)"
        },
        {
          "addr": 4198576,
          "bytes": "83 7d ec 01",
          "text": "cmpl $0x1,-0x14(%rbp)"
        },
        {
          "addr": 4198580,
          "bytes": "7f 05",
          "text": "jg 4010bb <fib+0x17>"
        },
        {
          "addr": 4198582,
          "bytes": "8b 45 ec",
          "text": "mov -0x14(%rbp),%eax"
        },
        {
          "addr": 4198585,
          "bytes": "eb 1e",
          "text": "jmp 4010d9 <fib+0x35>"
        },
        {
          "addr": 4198587,
          "bytes": "8b 45 ec",
          "text": "mov -0x14(%rbp),%eax"
        },
        {
          "addr": 4198590,
          "bytes": "83 e8 01",
          "text": "sub $0x1,%eax"
        },
        {
          "addr": 4198593,
          "bytes": "89 c7",
          "text": "mov %eax,%edi"
        },
        {
          "addr": 4198595,
          "bytes": "e8 dc ff ff ff",
          "text": "call 4010a4 <fib>"
        },
        {
          "addr": 4198600,
          "bytes": "89 c3",
          "text": "mov %eax,%ebx"
        },
        {
          "addr": 4198602,
          "bytes": "8b 45 ec",
          "text": "mov -0x14(%rbp),%eax"
        },
        {
          "addr": 4198605,
          "bytes": "83 e8 02",
          "text": "sub $0x2,%eax"
        },
        {
          "addr": 4198608,
          "bytes": "89 c7",
          "text": "mov %eax,%edi"
        },
        {
          "addr": 4198610,
          "bytes": "e8 cd ff ff ff",
          "text": "call 4010a4 <fib>"
        },
        {
          "addr": 4198615,
          "bytes": "01 d8",
          "text": "add %ebx,%eax"
        },
        {
          "addr": 4198617,
          "bytes": "48 8b 5d f8",
          "text": "mov -0x8(%rbp),%rbx"
        },
        {
          "addr": 4198621,
          "bytes": "c9",
          "text": "leave"
        },
        {
          "addr": 4198622,
          "bytes": "c3",
          "text": "ret"
        }
      ],
      "blocks": [
        {
          "id": 0,
          "start": 4198564,
          "end": 4198580,
          "succ": [
            2,
            1
          ],
          "lines": [
            "004010a4  push %rbp",
            "004010a5  mov %rsp,%rbp",
            "004010a8  push %rbx",
            "004010a9  sub $0x18,%rsp",
            "004010ad  mov %edi,-0x14(%rbp)",
            "004010b0  cmpl $0x1,-0x14(%rbp)",
            "004010b4  jg 4010bb <fib+0x17>"
          ]
        },
        {
          "id": 1,
          "start": 4198582,
          "end": 4198585,
          "succ": [
            5
          ],
          "lines": [
            "004010b6  mov -0x14(%rbp),%eax",
            "004010b9  jmp 4010d9 <fib+0x35>"
          ]
        },
        {
          "id": 2,
          "start": 4198587,
          "end": 4198595,
          "succ": [
            3
          ],
          "lines": [
            "004010bb  mov -0x14(%rbp),%eax",
            "004010be  sub $0x1,%eax",
            "004010c1  mov %eax,%edi",
            "004010c3  call 4010a4 <fib>"
          ]
        },
        {
          "id": 3,
          "start": 4198600,
          "end": 4198610,
          "succ": [
            4
          ],
          "lines": [
            "004010c8  mov %eax,%ebx",
            "004010ca  mov -0x14(%rbp),%eax",
            "004010cd  sub $0x2,%eax",
            "004010d0  mov %eax,%edi",
            "004010d2  call 4010a4 <fib>"
          ]
        },
        {
          "id": 4,
          "start": 4198615,
          "end": 4198615,
          "succ": [
            5
          ],
          "lines": [
            "004010d7  add %ebx,%eax"
          ]
        },
        {
          "id": 5,
          "start": 4198617,
          "end": 4198622,
          "succ": [],
          "lines": [
            "004010d9  mov -0x8(%rbp),%rbx",
            "004010dd  leave",
            "004010de  ret"
          ]
        }
      ],
      "blocks_count": 6,
      "insns_count": 22,
      "callers": 1,
      "loops": 0,
      "gotos": 0
    },
    {
      "name": "classify",
      "addr": 4198623,
      "signature": "int classify(int a0)",
      "lines": [
        {
          "t": "int classify(int a0)",
          "a": 4198623
        },
        {
          "t": "{",
          "a": 4198623
        },
        {
          "t": "    if (a0 == 0x30) {",
          "a": 4198634
        },
        {
          "t": "        return 1;",
          "a": 4198636
        },
        {
          "t": "    }",
          "a": 4198643
        },
        {
          "t": "    if (a0 == 0x31) {",
          "a": 4198647
        },
        {
          "t": "        return 2;",
          "a": 4198649
        },
        {
          "t": "    }",
          "a": 4198656
        },
        {
          "t": "    if (a0 > 0x60) {",
          "a": 4198660
        },
        {
          "t": "        if (a0 <= 0x7a) {",
          "a": 4198666
        },
        {
          "t": "            return 3;",
          "a": 4198668
        },
        {
          "t": "        }",
          "a": 4198675
        },
        {
          "t": "    }",
          "a": 4198675
        },
        {
          "t": "    return 4;",
          "a": 4198675
        },
        {
          "t": "}",
          "a": 4198681
        }
      ],
      "asm": [
        {
          "addr": 4198623,
          "bytes": "55",
          "text": "push %rbp"
        },
        {
          "addr": 4198624,
          "bytes": "48 89 e5",
          "text": "mov %rsp,%rbp"
        },
        {
          "addr": 4198627,
          "bytes": "89 7d fc",
          "text": "mov %edi,-0x4(%rbp)"
        },
        {
          "addr": 4198630,
          "bytes": "83 7d fc 30",
          "text": "cmpl $0x30,-0x4(%rbp)"
        },
        {
          "addr": 4198634,
          "bytes": "75 07",
          "text": "jne 4010f3 <classify+0x14>"
        },
        {
          "addr": 4198636,
          "bytes": "b8 01 00 00 00",
          "text": "mov $0x1,%eax"
        },
        {
          "addr": 4198641,
          "bytes": "eb 25",
          "text": "jmp 401118 <classify+0x39>"
        },
        {
          "addr": 4198643,
          "bytes": "83 7d fc 31",
          "text": "cmpl $0x31,-0x4(%rbp)"
        },
        {
          "addr": 4198647,
          "bytes": "75 07",
          "text": "jne 401100 <classify+0x21>"
        },
        {
          "addr": 4198649,
          "bytes": "b8 02 00 00 00",
          "text": "mov $0x2,%eax"
        },
        {
          "addr": 4198654,
          "bytes": "eb 18",
          "text": "jmp 401118 <classify+0x39>"
        },
        {
          "addr": 4198656,
          "bytes": "83 7d fc 60",
          "text": "cmpl $0x60,-0x4(%rbp)"
        },
        {
          "addr": 4198660,
          "bytes": "7e 0d",
          "text": "jle 401113 <classify+0x34>"
        },
        {
          "addr": 4198662,
          "bytes": "83 7d fc 7a",
          "text": "cmpl $0x7a,-0x4(%rbp)"
        },
        {
          "addr": 4198666,
          "bytes": "7f 07",
          "text": "jg 401113 <classify+0x34>"
        },
        {
          "addr": 4198668,
          "bytes": "b8 03 00 00 00",
          "text": "mov $0x3,%eax"
        },
        {
          "addr": 4198673,
          "bytes": "eb 05",
          "text": "jmp 401118 <classify+0x39>"
        },
        {
          "addr": 4198675,
          "bytes": "b8 04 00 00 00",
          "text": "mov $0x4,%eax"
        },
        {
          "addr": 4198680,
          "bytes": "5d",
          "text": "pop %rbp"
        },
        {
          "addr": 4198681,
          "bytes": "c3",
          "text": "ret"
        }
      ],
      "blocks": [
        {
          "id": 0,
          "start": 4198623,
          "end": 4198634,
          "succ": [
            2,
            1
          ],
          "lines": [
            "004010df  push %rbp",
            "004010e0  mov %rsp,%rbp",
            "004010e3  mov %edi,-0x4(%rbp)",
            "004010e6  cmpl $0x30,-0x4(%rbp)",
            "004010ea  jne 4010f3 <classify+0x14>"
          ]
        },
        {
          "id": 1,
          "start": 4198636,
          "end": 4198641,
          "succ": [
            8
          ],
          "lines": [
            "004010ec  mov $0x1,%eax",
            "004010f1  jmp 401118 <classify+0x39>"
          ]
        },
        {
          "id": 2,
          "start": 4198643,
          "end": 4198647,
          "succ": [
            4,
            3
          ],
          "lines": [
            "004010f3  cmpl $0x31,-0x4(%rbp)",
            "004010f7  jne 401100 <classify+0x21>"
          ]
        },
        {
          "id": 3,
          "start": 4198649,
          "end": 4198654,
          "succ": [
            8
          ],
          "lines": [
            "004010f9  mov $0x2,%eax",
            "004010fe  jmp 401118 <classify+0x39>"
          ]
        },
        {
          "id": 4,
          "start": 4198656,
          "end": 4198660,
          "succ": [
            7,
            5
          ],
          "lines": [
            "00401100  cmpl $0x60,-0x4(%rbp)",
            "00401104  jle 401113 <classify+0x34>"
          ]
        },
        {
          "id": 5,
          "start": 4198662,
          "end": 4198666,
          "succ": [
            7,
            6
          ],
          "lines": [
            "00401106  cmpl $0x7a,-0x4(%rbp)",
            "0040110a  jg 401113 <classify+0x34>"
          ]
        },
        {
          "id": 6,
          "start": 4198668,
          "end": 4198673,
          "succ": [
            8
          ],
          "lines": [
            "0040110c  mov $0x3,%eax",
            "00401111  jmp 401118 <classify+0x39>"
          ]
        },
        {
          "id": 7,
          "start": 4198675,
          "end": 4198675,
          "succ": [
            8
          ],
          "lines": [
            "00401113  mov $0x4,%eax"
          ]
        },
        {
          "id": 8,
          "start": 4198680,
          "end": 4198681,
          "succ": [],
          "lines": [
            "00401118  pop %rbp",
            "00401119  ret"
          ]
        }
      ],
      "blocks_count": 9,
      "insns_count": 20,
      "callers": 1,
      "loops": 0,
      "gotos": 0
    },
    {
      "name": "my_strlen",
      "addr": 4198682,
      "signature": "unsigned long my_strlen(char *a0)",
      "lines": [
        {
          "t": "unsigned long my_strlen(char *a0)",
          "a": 4198682
        },
        {
          "t": "{",
          "a": 4198682
        },
        {
          "t": "    char *v1 = a0;",
          "a": 4198694
        },
        {
          "t": "    while (*v1 != 0) {",
          "a": 4198712
        },
        {
          "t": "        v1 = v1 + 1;",
          "a": 4198700
        },
        {
          "t": "    }",
          "a": 4198714
        },
        {
          "t": "    return (unsigned long)(v1 - a0);",
          "a": 4198726
        },
        {
          "t": "}",
          "a": 4198731
        }
      ],
      "asm": [
        {
          "addr": 4198682,
          "bytes": "55",
          "text": "push %rbp"
        },
        {
          "addr": 4198683,
          "bytes": "48 89 e5",
          "text": "mov %rsp,%rbp"
        },
        {
          "addr": 4198686,
          "bytes": "48 89 7d e8",
          "text": "mov %rdi,-0x18(%rbp)"
        },
        {
          "addr": 4198690,
          "bytes": "48 8b 45 e8",
          "text": "mov -0x18(%rbp),%rax"
        },
        {
          "addr": 4198694,
          "bytes": "48 89 45 f8",
          "text": "mov %rax,-0x8(%rbp)"
        },
        {
          "addr": 4198698,
          "bytes": "eb 05",
          "text": "jmp 401131 <my_strlen+0x17>"
        },
        {
          "addr": 4198700,
          "bytes": "48 83 45 f8 01",
          "text": "addq $0x1,-0x8(%rbp)"
        },
        {
          "addr": 4198705,
          "bytes": "48 8b 45 f8",
          "text": "mov -0x8(%rbp),%rax"
        },
        {
          "addr": 4198709,
          "bytes": "0f b6 00",
          "text": "movzbl (%rax),%eax"
        },
        {
          "addr": 4198712,
          "bytes": "84 c0",
          "text": "test %al,%al"
        },
        {
          "addr": 4198714,
          "bytes": "75 f0",
          "text": "jne 40112c <my_strlen+0x12>"
        },
        {
          "addr": 4198716,
          "bytes": "48 8b 45 f8",
          "text": "mov -0x8(%rbp),%rax"
        },
        {
          "addr": 4198720,
          "bytes": "48 2b 45 e8",
          "text": "sub -0x18(%rbp),%rax"
        },
        {
          "addr": 4198724,
          "bytes": "5d",
          "text": "pop %rbp"
        },
        {
          "addr": 4198725,
          "bytes": "c3",
          "text": "ret"
        }
      ],
      "blocks": [
        {
          "id": 0,
          "start": 4198682,
          "end": 4198698,
          "succ": [
            2
          ],
          "lines": [
            "0040111a  push %rbp",
            "0040111b  mov %rsp,%rbp",
            "0040111e  mov %rdi,-0x18(%rbp)",
            "00401122  mov -0x18(%rbp),%rax",
            "00401126  mov %rax,-0x8(%rbp)",
            "0040112a  jmp 401131 <my_strlen+0x17>"
          ]
        },
        {
          "id": 1,
          "start": 4198700,
          "end": 4198700,
          "succ": [
            2
          ],
          "lines": [
            "0040112c  addq $0x1,-0x8(%rbp)"
          ]
        },
        {
          "id": 2,
          "start": 4198705,
          "end": 4198714,
          "succ": [
            1,
            3
          ],
          "lines": [
            "00401131  mov -0x8(%rbp),%rax",
            "00401135  movzbl (%rax),%eax",
            "00401138  test %al,%al",
            "0040113a  jne 40112c <my_strlen+0x12>"
          ]
        },
        {
          "id": 3,
          "start": 4198716,
          "end": 4198725,
          "succ": [],
          "lines": [
            "0040113c  mov -0x8(%rbp),%rax",
            "00401140  sub -0x18(%rbp),%rax",
            "00401144  pop %rbp",
            "00401145  ret"
          ]
        }
      ],
      "blocks_count": 4,
      "insns_count": 15,
      "callers": 1,
      "loops": 1,
      "gotos": 0
    },
    {
      "name": "_start",
      "addr": 4198726,
      "signature": "int _start(void)",
      "lines": [
        {
          "t": "int _start(void)",
          "a": 4198732
        },
        {
          "t": "{",
          "a": 4198732
        },
        {
          "t": "    int v1 = check_pin(\"4821\");",
          "a": 4198754
        },
        {
          "t": "    int v2 = fib(10);",
          "a": 4198764
        },
        {
          "t": "    int v3 = classify(0x61);",
          "a": 4198773
        },
        {
          "t": "    unsigned long v4 = my_strlen(&g_banner);",
          "a": 4198780
        },
        {
          "t": "    sys_write(1, &g_banner, v4);",
          "a": 4198796
        },
        {
          "t": "    sys_write(1, \"\\n\", 1);",
          "a": 4198806
        },
        {
          "t": "    return v1 + v2 + v3 + (int)v4 + g_attempts;",
          "a": 4198837
        },
        {
          "t": "}",
          "a": 4198837
        }
      ],
      "asm": [
        {
          "addr": 4198726,
          "bytes": "55",
          "text": "push %rbp"
        },
        {
          "addr": 4198727,
          "bytes": "48 89 e5",
          "text": "mov %rsp,%rbp"
        },
        {
          "addr": 4198730,
          "bytes": "48 83 ec 20",
          "text": "sub $0x20,%rsp"
        },
        {
          "addr": 4198734,
          "bytes": "48 c7 45 f8 1b 20 40",
          "text": "movq $0x40201b,-0x8(%rbp)"
        },
        {
          "addr": 4198742,
          "bytes": "48 8b 45 f8",
          "text": "mov -0x8(%rbp),%rax"
        },
        {
          "addr": 4198746,
          "bytes": "48 89 c7",
          "text": "mov %rax,%rdi"
        },
        {
          "addr": 4198749,
          "bytes": "e8 de fe ff ff",
          "text": "call 401040 <check_pin>"
        },
        {
          "addr": 4198754,
          "bytes": "89 45 f4",
          "text": "mov %eax,-0xc(%rbp)"
        },
        {
          "addr": 4198757,
          "bytes": "bf 0a 00 00 00",
          "text": "mov $0xa,%edi"
        },
        {
          "addr": 4198762,
          "bytes": "e8 35 ff ff ff",
          "text": "call 4010a4 <fib>"
        },
        {
          "addr": 4198767,
          "bytes": "89 45 f0",
          "text": "mov %eax,-0x10(%rbp)"
        },
        {
          "addr": 4198770,
          "bytes": "bf 61 00 00 00",
          "text": "mov $0x61,%edi"
        },
        {
          "addr": 4198775,
          "bytes": "e8 63 ff ff ff",
          "text": "call 4010df <classify>"
        },
        {
          "addr": 4198780,
          "bytes": "89 45 ec",
          "text": "mov %eax,-0x14(%rbp)"
        },
        {
          "addr": 4198783,
          "bytes": "48 8b 05 82 1e 00 00",
          "text": "mov 0x1e82(%rip),%rax # 403008 <g_banner>"
        },
        {
          "addr": 4198790,
          "bytes": "48 89 c7",
          "text": "mov %rax,%rdi"
        },
        {
          "addr": 4198793,
          "bytes": "e8 8c ff ff ff",
          "text": "call 40111a <my_strlen>"
        },
        {
          "addr": 4198798,
          "bytes": "48 89 45 e0",
          "text": "mov %rax,-0x20(%rbp)"
        },
        {
          "addr": 4198802,
          "bytes": "48 8b 05 6f 1e 00 00",
          "text": "mov 0x1e6f(%rip),%rax # 403008 <g_banner>"
        },
        {
          "addr": 4198809,
          "bytes": "48 8b 55 e0",
          "text": "mov -0x20(%rbp),%rdx"
        },
        {
          "addr": 4198813,
          "bytes": "48 89 c6",
          "text": "mov %rax,%rsi"
        },
        {
          "addr": 4198816,
          "bytes": "bf 01 00 00 00",
          "text": "mov $0x1,%edi"
        },
        {
          "addr": 4198821,
          "bytes": "e8 56 fe ff ff",
          "text": "call 401000 <sys_write>"
        },
        {
          "addr": 4198826,
          "bytes": "ba 01 00 00 00",
          "text": "mov $0x1,%edx"
        },
        {
          "addr": 4198831,
          "bytes": "be 20 20 40 00",
          "text": "mov $0x402020,%esi"
        },
        {
          "addr": 4198836,
          "bytes": "bf 01 00 00 00",
          "text": "mov $0x1,%edi"
        },
        {
          "addr": 4198841,
          "bytes": "e8 42 fe ff ff",
          "text": "call 401000 <sys_write>"
        },
        {
          "addr": 4198846,
          "bytes": "8b 55 f4",
          "text": "mov -0xc(%rbp),%edx"
        },
        {
          "addr": 4198849,
          "bytes": "8b 45 f0",
          "text": "mov -0x10(%rbp),%eax"
        },
        {
          "addr": 4198852,
          "bytes": "01 c2",
          "text": "add %eax,%edx"
        },
        {
          "addr": 4198854,
          "bytes": "8b 45 ec",
          "text": "mov -0x14(%rbp),%eax"
        },
        {
          "addr": 4198857,
          "bytes": "01 c2",
          "text": "add %eax,%edx"
        },
        {
          "addr": 4198859,
          "bytes": "48 8b 45 e0",
          "text": "mov -0x20(%rbp),%rax"
        },
        {
          "addr": 4198863,
          "bytes": "01 c2",
          "text": "add %eax,%edx"
        },
        {
          "addr": 4198865,
          "bytes": "8b 05 29 1e 00 00",
          "text": "mov 0x1e29(%rip),%eax # 403000 <g_attempts>"
        },
        {
          "addr": 4198871,
          "bytes": "01 d0",
          "text": "add %edx,%eax"
        },
        {
          "addr": 4198873,
          "bytes": "c9",
          "text": "leave"
        },
        {
          "addr": 4198874,
          "bytes": "c3",
          "text": "ret"
        }
      ],
      "blocks": [
        {
          "id": 0,
          "start": 4198726,
          "end": 4198749,
          "succ": [
            1
          ],
          "lines": [
            "00401146  push %rbp",
            "00401147  mov %rsp,%rbp",
            "0040114a  sub $0x20,%rsp",
            "0040114e  movq $0x40201b,-0x8(%rbp)",
            "00401156  mov -0x8(%rbp),%rax",
            "0040115a  mov %rax,%rdi",
            "0040115d  call 401040 <check_pin>"
          ]
        },
        {
          "id": 1,
          "start": 4198754,
          "end": 4198762,
          "succ": [
            2
          ],
          "lines": [
            "00401162  mov %eax,-0xc(%rbp)",
            "00401165  mov $0xa,%edi",
            "0040116a  call 4010a4 <fib>"
          ]
        },
        {
          "id": 2,
          "start": 4198767,
          "end": 4198775,
          "succ": [
            3
          ],
          "lines": [
            "0040116f  mov %eax,-0x10(%rbp)",
            "00401172  mov $0x61,%edi",
            "00401177  call 4010df <classify>"
          ]
        },
        {
          "id": 3,
          "start": 4198780,
          "end": 4198793,
          "succ": [
            4
          ],
          "lines": [
            "0040117c  mov %eax,-0x14(%rbp)",
            "0040117f  mov 0x1e82(%rip),%rax # 403008 <g_banner>",
            "00401186  mov %rax,%rdi",
            "00401189  call 40111a <my_strlen>"
          ]
        },
        {
          "id": 4,
          "start": 4198798,
          "end": 4198821,
          "succ": [
            5
          ],
          "lines": [
            "0040118e  mov %rax,-0x20(%rbp)",
            "00401192  mov 0x1e6f(%rip),%rax # 403008 <g_banner>",
            "00401199  mov -0x20(%rbp),%rdx",
            "0040119d  mov %rax,%rsi",
            "004011a0  mov $0x1,%edi",
            "004011a5  call 401000 <sys_write>"
          ]
        },
        {
          "id": 5,
          "start": 4198826,
          "end": 4198841,
          "succ": [
            6
          ],
          "lines": [
            "004011aa  mov $0x1,%edx",
            "004011af  mov $0x402020,%esi",
            "004011b4  mov $0x1,%edi",
            "004011b9  call 401000 <sys_write>"
          ]
        },
        {
          "id": 6,
          "start": 4198846,
          "end": 4198874,
          "succ": [],
          "lines": [
            "004011be  mov -0xc(%rbp),%edx",
            "004011c1  mov -0x10(%rbp),%eax",
            "004011c4  add %eax,%edx",
            "004011c6  mov -0x14(%rbp),%eax",
            "004011c9  add %eax,%edx",
            "004011cb  mov -0x20(%rbp),%rax",
            "004011cf  add %eax,%edx",
            "004011d1  mov 0x1e29(%rip),%eax # 403000 <g_attempts>",
            "004011d7  add %edx,%eax",
            "004011d9  leave",
            "004011da  ret"
          ]
        }
      ],
      "blocks_count": 7,
      "insns_count": 38,
      "callers": 0,
      "loops": 0,
      "gotos": 0
    }
  ],
  "phases": [
    {
      "code": "P0",
      "title": "Knowledge & Configuration",
      "artifact": "assertions + options",
      "detail": "symbol overrides, renames, option set",
      "ms": 0
    },
    {
      "code": "P1",
      "title": "Image & Code Partition",
      "artifact": "bytes, segments, symbol map",
      "detail": "2 PT_LOAD segments, 9 sections, 34 symbols",
      "ms": 2
    },
    {
      "code": "P2",
      "title": "Flow & Op-Graph Recovery",
      "artifact": "lifted ops + CFG",
      "detail": "7 functions, 121 instructions, 0 indirect calls",
      "ms": 9
    },
    {
      "code": "P3",
      "title": "Definition Web",
      "artifact": "SSA property + simplification",
      "detail": "184 statements simplified, 26 dead definitions removed, 3 string literals",
      "ms": 3
    },
    {
      "code": "P4",
      "title": "Call & Prototype Model",
      "artifact": "prototypes + calling convention",
      "detail": "11 parameters recovered, System V AMD64, 0 thunks",
      "ms": 1
    },
    {
      "code": "P5",
      "title": "Value & Type Facts",
      "artifact": "type lattice",
      "detail": "18 variables typed, 5 pointers",
      "ms": 1
    },
    {
      "code": "P6",
      "title": "Variable & Storage Model",
      "artifact": "named variables",
      "detail": "18 variables named (a0..a2, v1..v9)",
      "ms": 1
    },
    {
      "code": "P7",
      "title": "Region Hierarchy",
      "artifact": "dominators + loops",
      "detail": "3 natural loops over 24 blocks",
      "ms": 2
    },
    {
      "code": "P8",
      "title": "Structured AST & Goto Quality",
      "artifact": "statement tree",
      "detail": "0 gotos across 7 functions, 3 structured loops",
      "ms": 2
    },
    {
      "code": "P9",
      "title": "Surface Rendering",
      "artifact": "text + position map",
      "detail": "58 lines rendered with position maps",
      "ms": 1
    }
  ],
  "options": [
    {
      "name": "rangetest",
      "tier": "transform",
      "title": "Range test folding",
      "description": "Merge `c >= '0' && c <= '9'` into one unsigned subtraction test.",
      "values": [
        "merged",
        "split",
        "auto"
      ],
      "default": "auto",
      "implemented": true
    },
    {
      "name": "chainassoc",
      "tier": "transform",
      "title": "Boolean chain associativity",
      "description": "Print `a && b && c` flat, or nested as the block structure implies.",
      "values": [
        "flat",
        "tree"
      ],
      "default": "flat",
      "implemented": true
    },
    {
      "name": "loopexitcond",
      "tier": "transform",
      "title": "Loop exit condition folding",
      "description": "Fold `while (true) { if (!c) break; }` back into the loop condition.",
      "values": [
        "off",
        "on",
        "calltail",
        "alltail"
      ],
      "default": "calltail",
      "implemented": true
    },
    {
      "name": "postinc",
      "tier": "transform",
      "title": "Pointer post-increment",
      "description": "Render `v = *p; p = p + 1;` as `v = *p++;`.",
      "values": [
        "on",
        "off"
      ],
      "default": "on",
      "implemented": true
    },
    {
      "name": "strlenscan",
      "tier": "transform",
      "title": "strlen scan recovery",
      "description": "Recognise byte-at-a-time terminator scans.",
      "values": [
        "on",
        "off"
      ],
      "default": "on",
      "implemented": false
    },
    {
      "name": "stringcalls",
      "tier": "transform",
      "title": "String call recovery",
      "description": "Turn byte loops over two pointers into strcmp / strcpy.",
      "values": [
        "off",
        "auto",
        "on"
      ],
      "default": "auto",
      "implemented": false
    },
    {
      "name": "repstring",
      "tier": "transform",
      "title": "REP string idioms",
      "description": "Fold `rep movs` / `rep stos` into memcpy / memset.",
      "values": [
        "off",
        "on",
        "frame"
      ],
      "default": "frame",
      "implemented": false
    },
    {
      "name": "structdefs",
      "tier": "transform",
      "title": "Emit struct definitions",
      "description": "Synthesise struct_N definitions for pointer fields.",
      "values": [
        "off",
        "on"
      ],
      "default": "off",
      "implemented": false
    },
    {
      "name": "devectorize",
      "tier": "transform",
      "title": "Devectorise reductions",
      "description": "Collapse lane accumulators back into the scalar loop.",
      "values": [
        "off",
        "on"
      ],
      "default": "off",
      "implemented": false
    },
    {
      "name": "stdiomacro",
      "tier": "transform",
      "title": "stdio macro recovery",
      "description": "Reprint unlocked getc / putchar diamonds as macros.",
      "values": [
        "on",
        "off"
      ],
      "default": "on",
      "implemented": false
    },
    {
      "name": "demangler",
      "tier": "analysis",
      "title": "C++ demangling",
      "description": "Demangle Itanium C++ names before they reach the symbol table.",
      "values": [
        "on",
        "off"
      ],
      "default": "on",
      "implemented": true
    },
    {
      "name": "pltmarkup",
      "tier": "analysis",
      "title": "PLT / import markup",
      "description": "Name PLT stubs from relocation order.",
      "values": [
        "on",
        "off"
      ],
      "default": "on",
      "implemented": true
    },
    {
      "name": "calltargets",
      "tier": "analysis",
      "title": "Call-target discovery",
      "description": "Add every direct call destination to the function set.",
      "values": [
        "on",
        "off"
      ],
      "default": "on",
      "implemented": true
    },
    {
      "name": "stringrecovery",
      "tier": "rendering",
      "title": "String literals",
      "description": "Print printable NUL-terminated data at use sites.",
      "values": [
        "on",
        "off"
      ],
      "default": "on",
      "implemented": true
    },
    {
      "name": "addrdirectives",
      "tier": "rendering",
      "title": "Address directives",
      "description": "Emit address comments in the asm pane.",
      "values": [
        "on",
        "off"
      ],
      "default": "on",
      "implemented": true
    }
  ],
  "memory": [
    {
      "name": ".rodata",
      "addr": 4202496,
      "hex": "6b756e6120616e64726f69642073616d706c652062696e6172790034383231000a00"
    },
    {
      "name": ".data",
      "addr": 4206592,
      "hex": "07000000000000000020400000000000"
    }
  ],
  "knowledge": [
    [
      "P0",
      "option loopexitcond calltail",
      0
    ],
    [
      "P0",
      "rename sub_401040 -> check_pin",
      4198464
    ],
    [
      "P1",
      "entry 0x401146 from e_entry",
      4198726
    ],
    [
      "P1",
      "7 function symbols, 2 objects",
      0
    ],
    [
      "P2",
      "lifted 121 instructions, 24 blocks",
      0
    ],
    [
      "P3",
      "string literal at 0x402000",
      4202496
    ],
    [
      "P4",
      "params from rdi, rsi, rdx",
      4198400
    ],
    [
      "P5",
      "a0 : char * (byte load)",
      4198501
    ],
    [
      "P6",
      "stack slot -0x4 -> v1",
      4198472
    ],
    [
      "P7",
      "loop header 0x401072 (scc {0x401058, 0x401072})",
      4198514
    ],
    [
      "P8",
      "loopexitcond folded 1 while(true)",
      4198530
    ],
    [
      "P9",
      "line 5 -> 0x401082",
      4198530
    ]
  ]
};
