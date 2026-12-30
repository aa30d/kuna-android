/*
 * Kuna Android demo binary.
 *
 * Deliberately compiled at -O0 so the decompiler has real stack frames, explicit
 * comparisons and a couple of loops to recover. Built with -nostdlib and -static so the
 * image is self-contained, and with full symbols so the workbench can show names.
 *
 * Build: tools/build_sample.sh
 */
typedef unsigned long size_t;

int g_attempts = 7;
const char *g_banner = "kuna android sample binary";

/* Syscall wrapper: gives the lifter a real `syscall` instruction and a call boundary. */
long sys_write(int fd, const void *buf, size_t len) {
    long result;
    __asm__ volatile(
        "syscall"
        : "=a"(result)
        : "a"(1), "D"(fd), "S"(buf), "d"(len)
        : "rcx", "r11", "memory");
    return result;
}

void sys_exit(int code) {
    __asm__ volatile(
        "syscall"
        :
        : "a"(60), "D"(code)
        : "rcx", "r11", "memory");
    for (;;) {
    }
}

/* Byte-at-a-time loop with an accumulator: the shape P3/P8 have to structure. */
int check_pin(const char *s) {
    int sum = 0;
    int i;
    for (i = 0; s[i] != 0; i++) {
        sum += s[i];
    }
    g_attempts++;
    return sum == 0x1a2;
}

/* Recursion: two call sites and a real diamond. */
int fib(int n) {
    if (n < 2) {
        return n;
    }
    return fib(n - 1) + fib(n - 2);
}

/* If/else chain, the classic goto-quality test. */
int classify(int c) {
    if (c == '0') {
        return 1;
    } else if (c == '1') {
        return 2;
    } else if (c >= 'a' && c <= 'z') {
        return 3;
    } else {
        return 4;
    }
}

/* Pointer walk that should collapse into a post-increment shape. */
size_t my_strlen(const char *s) {
    const char *p = s;
    while (*p != 0) {
        p++;
    }
    return (size_t)(p - s);
}

int _start(void) {
    const char *pin = "4821";
    int ok = check_pin(pin);
    int f = fib(10);
    int c = classify('a');
    size_t len = my_strlen(g_banner);

    sys_write(1, g_banner, len);
    sys_write(1, "\n", 1);

    return ok + f + c + (int)len + g_attempts;
}
