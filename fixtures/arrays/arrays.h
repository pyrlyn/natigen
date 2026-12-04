#pragma once

struct matrix {
    float cells[4][4];
    char name[16];
};

struct packet {
    unsigned short length;
    unsigned char payload[];
};

extern int lookup_table[256];

void fill(int values[8], int count);
void sum_rows(const float rows[][4], int count, float *out);
struct packet *packet_new(unsigned short length);
