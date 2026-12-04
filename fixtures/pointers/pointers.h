#pragma once

typedef struct db_handle db_handle;
struct parser;

db_handle *db_open(const char *path);
void db_close(db_handle *handle);
int db_keys(db_handle *handle, char ***keys_out, unsigned long *count_out);
const char *const *db_names(const db_handle *handle);
void *db_userdata(db_handle *handle);
void db_set_userdata(db_handle *handle, const void *data);
struct parser *parser_new(void);
