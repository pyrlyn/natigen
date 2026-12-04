#pragma once

typedef int base_t;
typedef base_t level1_t;
typedef level1_t level2_t;

struct outer {
    struct inner {
        level2_t value;
    } first;
    struct inner second;
    enum outer_state { OUTER_IDLE, OUTER_BUSY } state;
};

typedef struct outer outer_t;
typedef outer_t *outer_ref;

level2_t outer_value(outer_ref outer);
