#pragma once

#include "ClipboardSnapshot.h"

// Pure selection shared by Android JNI delivery and the host-side unit test.
// Text delivery is independent: a rejected DIB never invalidates the snapshot.
static inline const LI_CLIP_ITEM* ProductivitySelectClipboardImage(
        const LI_CLIP_ITEM items[LI_CLIP_MAX_ITEMS], int count,
        uint8_t bmpHeader[LI_CLIP_BMP_HEADER_BYTES]) {
    const LI_CLIP_ITEM* png = NULL;
    const LI_CLIP_ITEM* jpeg = NULL;
    const LI_CLIP_ITEM* dib = NULL;
    for (int i = 0; i < count; i++) {
        if (items[i].kind == LI_CLIP_PNG) {
            png = &items[i];
        }
        else if (items[i].kind == LI_CLIP_JPEG || items[i].kind == LI_CLIP_JFIF) {
            jpeg = &items[i];
        }
        else if (items[i].kind == LI_CLIP_DIB) {
            dib = &items[i];
        }
    }
    if (png != NULL) {
        return png;
    }
    if (jpeg != NULL) {
        return jpeg;
    }
    if (dib != NULL && LiClipboardBmpHeader(dib->data, dib->size, bmpHeader) == 0) {
        return dib;
    }
    return NULL;
}
