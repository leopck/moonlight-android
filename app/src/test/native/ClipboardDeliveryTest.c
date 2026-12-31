#include <assert.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>

#include "ClipboardDelivery.h"

static void check_priority(void) {
    static const uint8_t byte = 1;
    LI_CLIP_ITEM items[LI_CLIP_MAX_ITEMS] = {
        { LI_CLIP_TEXT, &byte, 1 },
        { LI_CLIP_JPEG, &byte, 1 },
        { LI_CLIP_PNG, &byte, 1 },
        { LI_CLIP_JFIF, &byte, 1 },
    };
    uint8_t bmpHeader[LI_CLIP_BMP_HEADER_BYTES];
    const LI_CLIP_ITEM* image = ProductivitySelectClipboardImage(items, 4, bmpHeader);
    assert(image != NULL && image->kind == LI_CLIP_PNG);
}

static void check_jpeg_before_dib(void) {
    uint8_t dib[40] = { 40, 0, 0, 0 };
    LI_CLIP_ITEM items[LI_CLIP_MAX_ITEMS] = {
        { LI_CLIP_TEXT, dib, sizeof(dib) },
        { LI_CLIP_DIB, dib, sizeof(dib) },
        { LI_CLIP_JPEG, dib, sizeof(dib) },
    };
    uint8_t bmpHeader[LI_CLIP_BMP_HEADER_BYTES];
    const LI_CLIP_ITEM* image = ProductivitySelectClipboardImage(items, 3, bmpHeader);
    assert(image != NULL && image->kind == LI_CLIP_JPEG);
}

static void check_bad_dib_is_skipped(void) {
    uint8_t dib[40] = { 1, 2, 3 };
    LI_CLIP_ITEM items[LI_CLIP_MAX_ITEMS] = {
        { LI_CLIP_TEXT, dib, sizeof(dib) },
        { LI_CLIP_DIB, dib, sizeof(dib) },
    };
    uint8_t bmpHeader[LI_CLIP_BMP_HEADER_BYTES];
    assert(ProductivitySelectClipboardImage(items, 2, bmpHeader) == NULL);
}

int main(void) {
    check_priority();
    check_jpeg_before_dib();
    check_bad_dib_is_skipped();
    puts("native clipboard image priority and DIB validation: PASS");
    return 0;
}
