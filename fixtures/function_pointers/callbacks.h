#pragma once

typedef void (*event_callback)(int event, void *user_data);
typedef int compare_fn(const void *a, const void *b);

struct handlers {
    event_callback on_event;
    int (*on_error)(int code, const char *message);
    void *user_data;
};

void register_callback(event_callback callback, void *user_data);
void sort_items(void *items, unsigned long count, unsigned long size, compare_fn *compare);
event_callback current_callback(void);
void (*signal_handler(int signal, void (*handler)(int)))(int);
