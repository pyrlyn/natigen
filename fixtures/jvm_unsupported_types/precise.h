#pragma once

typedef long double extended_t;

double to_double(double value);
long double precise_sum(long double a, long double b);
extended_t precise_scale(extended_t value);
void store_wide(__int128 *slot);
