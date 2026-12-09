#ifndef ACME_TYPES_H
#define ACME_TYPES_H
typedef enum { ACME_OK = 0, ACME_FAILED = 1 } acme_status;
typedef struct acme_options { int verbose; } acme_options;
#endif
