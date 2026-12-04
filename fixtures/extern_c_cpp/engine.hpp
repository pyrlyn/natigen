#pragma once

#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct engine engine;

engine *engine_create(size_t threads);
void engine_destroy(engine *e);
int engine_run(engine *e, const char *script);

#ifdef __cplusplus
}
#endif
