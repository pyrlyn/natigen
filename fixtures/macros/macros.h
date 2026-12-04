#ifndef MACROS_H
#define MACROS_H

#define VERSION_MAJOR 2
#define VERSION_MINOR 13
#define VERSION ((VERSION_MAJOR << 16) | VERSION_MINOR)
#define PI 3.14159
#define GREETING "hello"
#define MASK (0xFFu & ~0x0Fu)
#define SQUARE(x) ((x) * (x))
#define MAX(a, b) ((a) > (b) ? (a) : (b))
#define EMPTY_MARKER

int version(void);

#endif
