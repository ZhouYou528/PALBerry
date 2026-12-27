/* Freestanding arithmetic kernel. Same unsigned operations in Kernel.java. */
unsigned anchor = 1;
const char sys[] __attribute__((section(".cibylstrtab"))) = { 0 };
unsigned probe(unsigned x, unsigned steps) {
    while (steps--) {
        x ^= x << 13;
        x ^= x >> 17;
        x ^= x << 5;
        x += 0x79b9;
    }
    return x;
}
