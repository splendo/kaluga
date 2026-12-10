/* No-reboot delivery of bt-transport-override=10 to bluetoothd, built per runner.
 *
 * Identical mechanism to btvirt_poke2.c (the proven macOS 26.4 variant): a DYLD-inserted
 * dylib whose constructor pokes FindTransportType's cached transport-index global to 10 and
 * marks its dispatch_once predicate done (~0), so the accessor the VM power-on gate calls
 * returns 10 without the board-id default overwriting the cache. No sysctlbyname interpose
 * (that breaks the daemon's stack init). Harmless no-op in any other injected process.
 *
 * The two global addresses are NOT hardcoded here: derive_offsets.py reads the runner's own
 * /usr/sbin/bluetoothd and the build passes them in, so nothing is baked to one OS build:
 *   cc -arch arm64e -dynamiclib -DCACHED_FA=<cached> -DPRED_FA=<pred> -o poke.dylib btvirt_poke_ci.c
 * Addresses are unslid file VAs (image base = __TEXT vmaddr); the constructor adds the
 * runtime slide from _dyld_get_image_vmaddr_slide of the MH_EXECUTE image. */
#include <string.h>
#include <stdint.h>
#include <mach-o/dyld.h>
#include <mach-o/loader.h>
#include <os/log.h>

#ifndef CACHED_FA
#error "define CACHED_FA (int32 transport-index cache VA) at compile time"
#endif
#ifndef PRED_FA
#error "define PRED_FA (dispatch_once predicate VA) at compile time"
#endif

__attribute__((constructor)) static void init(void) {
    const char *exe = 0; intptr_t slide = 0; int found = 0;
    uint32_t n = _dyld_image_count();
    for (uint32_t i = 0; i < n; i++) {
        const struct mach_header *h = _dyld_get_image_header(i);
        if (h && h->filetype == MH_EXECUTE) {
            exe = _dyld_get_image_name(i);
            slide = _dyld_get_image_vmaddr_slide(i);
            found = 1; break;
        }
    }
    if (!found || !exe || !strstr(exe, "bluetoothd")) return;
    volatile int32_t *cached = (int32_t *)((uintptr_t)(CACHED_FA) + slide);
    volatile int64_t *pred   = (int64_t *)((uintptr_t)(PRED_FA) + slide);
    int32_t before = *cached;
    *cached = 10;
    *pred = ~0LL;
    os_log(OS_LOG_DEFAULT, "BTVCPOKE exe=%{public}s slide=0x%lx cached %d->%d",
           exe, (long)slide, before, *cached);
}
