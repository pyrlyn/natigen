#pragma once

enum color {
    COLOR_RED,
    COLOR_GREEN,
    COLOR_BLUE
};

enum permission {
    PERMISSION_NONE = 0,
    PERMISSION_READ = 1 << 0,
    PERMISSION_WRITE = 1 << 1,
    PERMISSION_EXECUTE = 1 << 2,
    PERMISSION_ALL = PERMISSION_READ | PERMISSION_WRITE | PERMISSION_EXECUTE
};

enum small_code : unsigned char {
    SMALL_OK = 0,
    SMALL_FAIL = 200
};

typedef enum {
    LEVEL_LOW = -1,
    LEVEL_MID = 0,
    LEVEL_HIGH = 1
} level_t;

enum {
    BUFFER_SIZE = 4096
};

enum color mix(enum color a, enum color b);
int has_permission(unsigned int granted, enum permission wanted);
level_t clamp_level(level_t level);
