#pragma once

struct point {
    int x;
    int y;
};

union number {
    int i;
    float f;
    double d;
};

struct tagged {
    int tag;
    union {
        int as_int;
        float as_float;
    };
    struct {
        short width;
        short height;
    } size;
};

struct __attribute__((packed)) packed_header {
    char kind;
    int length;
};

struct flags_word {
    unsigned int ready : 1;
    unsigned int mode : 3;
    unsigned int : 0;
    unsigned int count : 12;
};

typedef struct {
    double re;
    double im;
} complex_pair;

struct point midpoint(struct point a, struct point b);
union number parse_number(const char *text);
