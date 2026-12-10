#!/usr/bin/env python3
"""Derive the three bt-transport-override poke addresses from an arm64e bluetoothd.

Outputs (unslid file VAs, image base = __TEXT vmaddr, zero slide; the runtime poke
adds _dyld_get_image_vmaddr_slide):
  - accessor      : the dispatch_once accessor that returns the cached transport index
  - cached int32  : FindTransportType's cached transport-index global (poke to 10)
  - predicate     : the accessor's dispatch_once predicate global  (poke to ~0)

Anchoring (no fixed byte patterns, survives codegen drift):
  1. the "kern.bootargs" C string and its single code xref  -> FindTransportType (FTT)
  2. the sysctlbyname(name="kern.bootargs", ...) call right after that xref
  3. the 32-bit global FTT stores the parsed index into      -> cached int32 global
  4. the dispatch_once fast-path idiom (ldr pred; cmn #1; b.cond; ldr w0 cached; ret)
     whose cached load reads that same global                -> accessor + predicate

Needs: capstone, and otool on PATH (to name the sysctlbyname stub; optional sanity).
"""
import re, struct, subprocess, sys
from capstone import Cs, CS_ARCH_ARM64, CS_MODE_LITTLE_ENDIAN
from capstone.arm64 import (ARM64_OP_IMM, ARM64_OP_REG, ARM64_OP_MEM,
                            ARM64_INS_ADRP, ARM64_INS_ADD, ARM64_INS_LDR,
                            ARM64_INS_STR, ARM64_INS_CMN, ARM64_INS_CMP,
                            ARM64_INS_RET, ARM64_INS_BL)

GROUND_TRUTH = {'accessor': 0x100150f68, 'cached': 0x100acb030, 'predicate': 0x100ad72d8}


class MachO:
    def __init__(self, path):
        self.path = path
        raw = open(path, 'rb').read()
        self.data = self._arm64e_slice(raw)
        magic = struct.unpack_from('<I', self.data, 0)[0]
        if magic != 0xfeedfacf:
            raise SystemExit(f'{path}: no little-endian 64-bit Mach-O (magic {magic:#x})')
        cputype = struct.unpack_from('<i', self.data, 4)[0]
        if cputype != 0x0100000c:    # CPU_TYPE_ARM64
            raise SystemExit(f'{path}: slice is not arm64 (cputype {cputype:#x}); '
                             'this technique is arm64e-only')
        self.segs = []            # (name, vmaddr, vmsize, fileoff, filesize)
        self.sects = {}           # (seg, sect) -> (addr, size, offset)
        ncmds = struct.unpack_from('<I', self.data, 16)[0]
        off = 32
        for _ in range(ncmds):
            cmd, cmdsize = struct.unpack_from('<II', self.data, off)
            if cmd == 0x19:       # LC_SEGMENT_64
                seg = self.data[off+8:off+24].split(b'\0')[0].decode()
                vmaddr, vmsize, fileoff, filesize = struct.unpack_from('<QQQQ', self.data, off+24)
                nsects = struct.unpack_from('<I', self.data, off+64)[0]
                self.segs.append((seg, vmaddr, vmsize, fileoff, filesize))
                so = off + 72
                for _s in range(nsects):
                    sn = self.data[so:so+16].split(b'\0')[0].decode()
                    sg = self.data[so+16:so+32].split(b'\0')[0].decode()
                    addr, size = struct.unpack_from('<QQ', self.data, so+32)
                    soff = struct.unpack_from('<I', self.data, so+48)[0]
                    self.sects[(sg, sn)] = (addr, size, soff)
                    so += 80
            off += cmdsize
        self.text_base = next(v for n, v, *_ in self.segs if n == '__TEXT')

    @staticmethod
    def _arm64e_slice(raw):
        """If raw is a fat binary, return the arm64e (or arm64) sub-slice; else raw."""
        magic = struct.unpack_from('>I', raw, 0)[0]
        if magic not in (0xcafebabe, 0xcafebabf):   # FAT_MAGIC / FAT_MAGIC_64
            return raw
        is64 = magic == 0xcafebabf
        nfat = struct.unpack_from('>I', raw, 4)[0]
        off = 8
        arm_slices = []   # (subtype, offset, size)
        for _ in range(nfat):
            if is64:
                cput, cst, o, sz, _al = struct.unpack_from('>iiQQI', raw, off); off += 32
            else:
                cput, cst, o, sz, _al = struct.unpack_from('>iiIII', raw, off); off += 20
            if cput == 0x0100000c:   # CPU_TYPE_ARM64
                arm_slices.append(((cst & 0x00ffffff), o, sz))
        if not arm_slices:
            raise SystemExit('fat binary has no arm64 slice (arm64e-only technique)')
        # prefer arm64e (subtype 2); else first arm64
        arm_slices.sort(key=lambda s: 0 if s[0] == 2 else 1)
        _st, o, sz = arm_slices[0]
        return raw[o:o+sz]

    def off_of(self, va):
        for _n, v0, _vs, fo, fs in self.segs:
            if v0 <= va < v0 + fs:
                return va - v0 + fo
        return None

    def sect_of(self, va):
        for (sg, sn), (addr, size, _o) in self.sects.items():
            if addr <= va < addr + size:
                return f'{sg},{sn}'
        return None

    def cstr_at(self, va):
        o = self.off_of(va)
        if o is None:
            return None
        e = self.data.index(b'\0', o)
        return self.data[o:e].decode('utf-8', 'replace')

    def find_cstring(self, s):
        addr, size, soff = self.sects.get(('__TEXT', '__cstring'), (None, None, None))
        out = []
        if addr is None:
            return out
        b = s.encode() + b'\0'
        blk = self.data[soff:soff+size]
        i = blk.find(b)
        while i != -1:
            # require NUL-preceded (start of a string, not a tail match)
            if i == 0 or blk[i-1] == 0:
                out.append(addr + i)
            i = blk.find(b, i+1)
        return out

    def defined_symbols(self):
        """VA -> name for defined symbols, via LC_SYMTAB (nlist_64)."""
        out = {}
        off = 32
        ncmds = struct.unpack_from('<I', self.data, 16)[0]
        for _ in range(ncmds):
            cmd, cmdsize = struct.unpack_from('<II', self.data, off)
            if cmd == 0x2:   # LC_SYMTAB
                symoff, nsyms, stroff, strsize = struct.unpack_from('<IIII', self.data, off+8)
                for i in range(nsyms):
                    n_strx, n_type, n_sect, n_desc, n_value = struct.unpack_from(
                        '<IBBHQ', self.data, symoff + i*16)
                    if n_value and (n_type & 0x0e) == 0x0e:  # N_SECT defined
                        end = self.data.index(b'\0', stroff + n_strx)
                        out[n_value] = self.data[stroff+n_strx:end].decode('utf-8', 'replace')
                break
            off += cmdsize
        return out

    def stub_symbols(self):
        """stub VA -> symbol name, via otool -Iv (best effort)."""
        out = {}
        try:
            txt = subprocess.run(['otool', '-Iv', self.path], capture_output=True,
                                 text=True).stdout
        except Exception:
            return out
        for ln in txt.splitlines():
            # entries: "0x<addr>  <index>  <name>" under an "Indirect symbols for (...)" header
            m = re.match(r'\s*(0x[0-9a-fA-F]+)\s+\d+\s+(\S+)\s*$', ln)
            if m:
                out[int(m.group(1), 16)] = m.group(2)
        return out


def decode_text(mo):
    addr, size, soff = mo.sects[('__TEXT', '__text')]
    md = Cs(CS_ARCH_ARM64, CS_MODE_LITTLE_ENDIAN)
    md.detail = True
    code = mo.data[soff:soff+size]
    # arm64 is fixed 4-byte; capstone stops at an opcode it can't decode (arm64e PAC
    # variants, new encodings). Re-sync 4 bytes past each stall so coverage is complete.
    out = []
    pos = 0
    while pos < size:
        got = False
        for ins in md.disasm(code[pos:], addr + pos):
            out.append(ins)
            got = True
        # advance to just past the last decoded insn, else skip one word
        if got:
            pos = out[-1].address - addr + 4
        else:
            pos += 4
    return addr, out


def imm(op):
    return op.imm


# capstone instruction groups that end a basic block (clear adrp/add tracking there,
# so a materialised global address only counts when its adrp is in the same block)
from capstone import CS_GRP_JUMP, CS_GRP_CALL, CS_GRP_RET, CS_GRP_INT
_BOUNDARY_GRPS = {CS_GRP_JUMP, CS_GRP_CALL, CS_GRP_RET, CS_GRP_INT}


def is_boundary(ins):
    return any(g in _BOUNDARY_GRPS for g in ins.groups)


def derive(path, verbose=False):
    mo = MachO(path)
    stubs = mo.stub_symbols()
    defsyms = mo.defined_symbols()
    # Primary anchor: the override name FindTransportType parses. "kern.bootargs" is read by
    # several sysctl callers; "bt-transport-override" is semantically FTT's and far more
    # specific. Require it; fall back to kern.bootargs only if the override string is absent.
    ov = mo.find_cstring('bt-transport-override')
    kb = mo.find_cstring('kern.bootargs')
    if not kb:
        raise Derivation('no "kern.bootargs" string in this binary')
    kb_va = kb[0] if len(kb) == 1 else None  # used only for sysctl confirmation
    anchor_name = 'bt-transport-override' if ov else 'kern.bootargs'
    anchor_vas = set(ov) if ov else set(kb)
    text_start, insns = decode_text(mo)

    # linear sweep: track adrp page per reg, resolve adrp+add and adrp+ldr globals,
    # block-locally. Collect anchor-string xrefs, kern.bootargs xrefs, and prologues.
    adrp_page = {}
    reg_val = {}
    pacibsp = []
    anchor_xrefs = []    # (idx, addr) materialising the anchor string
    kb_xrefs = []        # (idx, addr) materialising kern.bootargs
    for idx, ins in enumerate(insns):
        m = ins.id
        if m == ARM64_INS_ADRP:
            adrp_page[ins.operands[0].reg] = imm(ins.operands[1])
            reg_val.pop(ins.operands[0].reg, None)
        elif m == ARM64_INS_ADD:
            ops = ins.operands
            if len(ops) == 3 and ops[1].type == ARM64_OP_REG and ops[2].type == ARM64_OP_IMM:
                base = adrp_page.get(ops[1].reg)
                if base is not None:
                    v = base + imm(ops[2])
                    reg_val[ops[0].reg] = v
                    if v in anchor_vas: anchor_xrefs.append((idx, ins.address))
                    if v == kb_va: kb_xrefs.append((idx, ins.address))
        elif m == ARM64_INS_LDR:
            ops = ins.operands
            if len(ops) == 2 and ops[1].type == ARM64_OP_MEM and ops[1].mem.index == 0:
                base = adrp_page.get(ops[1].mem.base)
                if base is not None:
                    v = base + ops[1].mem.disp
                    if v in anchor_vas: anchor_xrefs.append((idx, ins.address))
                    if v == kb_va: kb_xrefs.append((idx, ins.address))
            adrp_page.pop(ops[0].reg, None)
        elif ins.mnemonic in ('pacibsp', 'paciasp'):
            pacibsp.append(ins.address)
        if is_boundary(ins):
            adrp_page.clear(); reg_val.clear()

    if len(anchor_xrefs) != 1:
        raise Derivation(f'expected exactly one code xref to "{anchor_name}" (FindTransportType); '
                         f'found {len(anchor_xrefs)} at {[hex(a) for _i, a in anchor_xrefs]}. '
                         'If several, scope to the one whose function also calls '
                         'sysctlbyname("kern.bootargs").')
    anc_idx, anc_addr = anchor_xrefs[0]

    # function bounds for FTT: [largest pacibsp <= anchor xref, next pacibsp)
    ftt_start = max((a for a in pacibsp if a <= anc_addr), default=text_start)
    ftt_end = min((a for a in pacibsp if a > anc_addr), default=insns[-1].address + 4)

    # (2) confirm FTT reads kern.bootargs via sysctlbyname (kb xref inside FTT, bl next).
    sysctl_ok, sysctl_sym = False, None
    for ki, ka in kb_xrefs:
        if ftt_start <= ka < ftt_end:
            for j in range(ki, min(ki + 12, len(insns))):
                if insns[j].id == ARM64_INS_BL:
                    tgt = imm(insns[j].operands[0])
                    sysctl_sym = stubs.get(tgt) or defsyms.get(tgt)
                    sysctl_ok = (sysctl_sym is None) or ('sysctl' in sysctl_sym)
                    break
            break

    # (3) 32-bit stores FTT makes to a tracked global -> cached-index candidates.
    # Scoped strictly to FTT. No block-local clearing here: FTT hoists the cached-global
    # page into a callee-saved register (adrp x26,page before its parse loop; str w,[x26,#off]
    # after it), so the page must survive the intervening branches. Within one function a
    # tracked adrp page is reliable until that register is reassigned.
    adrp_page = {}; reg_val = {}
    cached_writes = set()
    for ins in insns:
        if ins.address < ftt_start:
            continue
        if ins.address >= ftt_end:
            break
        if ins.id == ARM64_INS_ADRP:
            adrp_page[ins.operands[0].reg] = imm(ins.operands[1])
            reg_val.pop(ins.operands[0].reg, None)
        elif ins.id == ARM64_INS_ADD:
            ops = ins.operands
            if len(ops) == 3 and ops[1].type == ARM64_OP_REG and ops[2].type == ARM64_OP_IMM:
                base = adrp_page.get(ops[1].reg)
                if base is not None:
                    reg_val[ops[0].reg] = base + imm(ops[2])
        elif ins.id == ARM64_INS_STR:
            ops = ins.operands
            # str w<n>, [x<base>, #off]  -> 32-bit store to a global
            if ops[0].type == ARM64_OP_REG and ins.reg_name(ops[0].reg).startswith('w') \
               and ops[1].type == ARM64_OP_MEM:
                base_reg = ops[1].mem.base
                disp = ops[1].mem.disp
                pg = adrp_page.get(base_reg)
                rv = reg_val.get(base_reg)
                if rv is not None:
                    cached_writes.add(rv + disp)
                elif pg is not None:
                    cached_writes.add(pg + disp)

    # (4) dispatch_once accessor idiom, keyed on `ret`.
    accessors = []   # (addr, pred_va, cached_va)
    adrp_page = {}
    page_hist = {}   # per-index snapshot not needed; use local reconstruct below

    def resolve_ldr_global(i):
        """If insns[i] is `ldr <reg>, [<breg>, #off]` with <breg> set by a nearby adrp,
        return (dest_reg_name, global_va); else None."""
        ins = insns[i]
        if ins.id != ARM64_INS_LDR:
            return None
        ops = ins.operands
        if len(ops) != 2 or ops[1].type != ARM64_OP_MEM:
            return None
        breg = ops[1].mem.base
        disp = ops[1].mem.disp
        for k in range(i - 1, max(i - 4, -1), -1):
            p = insns[k]
            if p.id == ARM64_INS_ADRP and p.operands[0].reg == breg:
                return (ins.reg_name(ops[0].reg), imm(p.operands[1]) + disp)
            if p.id == ARM64_INS_ADD and p.operands[0].reg == breg:
                return None  # base was add-adjusted; not a simple adrp global
        return None

    for i, ins in enumerate(insns):
        if ins.id != ARM64_INS_RET:
            continue
        # walk back over the fast-path idiom
        # want: ... adrp;ldr x->pred ; cmn/cmp #1/-1 ; b.cond ; adrp;ldr w0->cached ; ret
        if i < 5:
            continue
        cached = resolve_ldr_global(i - 1)
        if not cached or cached[0] != 'w0':
            continue
        # find the cmn/cmp (#1 / #-1) and predicate ldr before the conditional branch
        pred = None
        cond_ok = False
        cmp_ok = False
        for k in range(i - 2, max(i - 9, -1), -1):
            p = insns[k]
            if p.mnemonic.startswith('b.'):
                cond_ok = True
            elif p.id in (ARM64_INS_CMN, ARM64_INS_CMP):
                # cmn x,#1  == compare with -1 (dispatch_once "done" sentinel)
                ops = p.operands
                if len(ops) >= 2 and ops[-1].type == ARM64_OP_IMM:
                    val = imm(ops[-1])
                    if (p.id == ARM64_INS_CMN and val == 1) or (p.id == ARM64_INS_CMP and val in (-1, 0xffffffffffffffff)):
                        cmp_ok = True
            elif p.id == ARM64_INS_LDR:
                g = resolve_ldr_global(k)
                if g and not g[0].startswith('w'):
                    pred = g[1]
                    break
        if cached and pred and cond_ok and cmp_ok:
            # accessor entry = start of the predicate adrp (walk back to the adrp feeding pred ldr)
            accessors.append((None, pred, cached[1], ins.address))

    # choose the accessor whose cached global FTT writes
    matches = [a for a in accessors if a[2] in cached_writes]
    if not matches:
        raise Derivation(
            'no dispatch_once accessor reads a cached global that FindTransportType writes.\n'
            f'  FTT cached-store candidates: {sorted(hex(x) for x in cached_writes)}\n'
            f'  accessor idiom cached loads: {sorted(set(hex(a[2]) for a in accessors))}\n'
            '  -> the accessor idiom likely drifted; widen the fast-path window / relax the '
            'cmn-#1 sentinel check, or anchor the accessor via its dispatch_once(pred, block) '
            'call where the block invoke references the kern.bootargs xref.')
    if len(set((m[1], m[2]) for m in matches)) != 1:
        raise Derivation(f'ambiguous accessor; candidates (pred,cached): '
                         f'{sorted(set((hex(m[1]),hex(m[2])) for m in matches))}')
    _none, pred_va, cached_va, ret_addr = matches[0]

    # accessor entry = first instruction of the function containing ret_addr's idiom:
    # walk back from the ret to the predicate adrp that begins the fast path.
    acc_addr = None
    ret_i = next(k for k, ins in enumerate(insns) if ins.address == ret_addr)
    for k in range(ret_i - 1, max(ret_i - 9, -1), -1):
        p = insns[k]
        if p.id == ARM64_INS_ADRP and k + 1 < len(insns):
            nxt = insns[k+1]
            g = resolve_ldr_global(k+1)
            if g and g[1] == pred_va:
                acc_addr = p.address
                break
    if acc_addr is None:
        acc_addr = ret_addr  # fallback: report the ret site

    return {
        'binary': path,
        'image_base': mo.text_base,
        'accessor': acc_addr,
        'cached': cached_va,
        'predicate': pred_va,
        'anchor_name': anchor_name,
        'anchor_xref': anc_addr,
        'sysctl_sym': sysctl_sym,
        'sysctl_ok': sysctl_ok,
        'cached_sect': mo.sect_of(cached_va),
        'pred_sect': mo.sect_of(pred_va),
        'acc_sect': mo.sect_of(acc_addr),
    }


class Derivation(Exception):
    pass


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        print('usage: derive_offsets.py <bluetoothd-arm64e> [more...] [--check]')
        return 2
    args = [a for a in sys.argv[1:] if not a.startswith('--')]
    check = '--check' in sys.argv
    sh = '--sh' in sys.argv    # emit shell assignments for the one binary, nothing else
    if sh:
        r = derive(args[0])
        print(f'ACCESSOR={r["accessor"]:#x}')
        print(f'CACHED_FA={r["cached"]:#x}')
        print(f'PRED_FA={r["predicate"]:#x}')
        return 0
    rc = 0
    for path in args:
        print(f'\n==== {path} ====')
        try:
            r = derive(path)
        except Derivation as e:
            print(f'  DERIVATION FAILED: {e}')
            rc = 1
            continue
        print(f'  image base (unslid)   : {r["image_base"]:#x}')
        print(f'  FTT anchor            : "{r["anchor_name"]}" (single xref @ {r["anchor_xref"]:#x})')
        print(f'  sysctl call symbol    : {r["sysctl_sym"]}  (ok={r["sysctl_ok"]})')
        print(f'  accessor              : {r["accessor"]:#x}   [{r["acc_sect"]}]')
        print(f'  cached int32 global   : {r["cached"]:#x}   [{r["cached_sect"]}]')
        print(f'  dispatch_once pred    : {r["predicate"]:#x}   [{r["pred_sect"]}]')
        # sanity: globals in data/bss, accessor in text
        ok = True
        if not (r['acc_sect'] and '__text' in r['acc_sect']):
            print('  WARN: accessor not in __TEXT,__text'); ok = False
        for nm, key in (('cached', 'cached_sect'), ('predicate', 'pred_sect')):
            if not (r[key] and ('__data' in r[key] or '__bss' in r[key] or '__common' in r[key])):
                print(f'  WARN: {nm} global not in a data/bss section ({r[key]})'); ok = False
        if not r['sysctl_ok']:
            print('  WARN: call after kern.bootargs xref did not resolve to sysctlbyname'); ok = False
        if check:
            gt = GROUND_TRUTH
            got = {k: r[k] for k in gt}
            if got == gt:
                print('  CHECK: matches 26.4 ground truth exactly')
            else:
                print(f'  CHECK FAILED: expected {{k:hex}} {{{", ".join(f"{k}:{v:#x}" for k,v in gt.items())}}}')
                rc = 1
        if not ok:
            rc = 1
    return rc


if __name__ == '__main__':
    sys.exit(main())
