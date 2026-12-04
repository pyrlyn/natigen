#ifndef FUNCTIONS_H
#define FUNCTIONS_H

void reset(void);
int add(int a, int b);
unsigned long long widen(unsigned char small, short medium, long large);
double scale(float factor, double value);
_Bool is_ready(void);
int log_message(const char *format, ...);
int legacy();
int add(int a, int b);

#endif
