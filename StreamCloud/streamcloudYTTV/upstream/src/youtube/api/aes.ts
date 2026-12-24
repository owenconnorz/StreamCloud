// AES-128 in CTR mode, for Onesie (api/onesie.ts): this TV's Web Crypto has HMAC-SHA256 but no AES-CTR
// ("NotSupportedError"). Table-driven (FIPS-197 with the four round tables), encryption only: CTR decrypts by encrypting
// the counter blocks too. The counter is the whole 16-byte block, counted up big-endian (as Web Crypto's length 128).

/** The S-box and the four round tables (built once, on first use). Signed 32-bit words throughout: the TV's engine
 * (Chrome 38) keeps those as plain integers, where an unsigned word past 2^31 becomes a number on the heap */
var SBOX: Uint8Array | null = null;
var T0: Int32Array;
var T1: Int32Array;
var T2: Int32Array;
var T3: Int32Array;

function tables(): void {
    var sbox = new Uint8Array(256);
    var t0 = new Int32Array(256);
    var t1 = new Int32Array(256);
    var t2 = new Int32Array(256);
    var t3 = new Int32Array(256);
    // Powers and logarithms of 3 in GF(2^8), for the inverses the S-box is made of
    var pow = new Uint8Array(256);
    var log = new Uint8Array(256);
    for (var i = 0, x = 1; i < 256; i++) {
        pow[i] = x;
        log[x] = i;
        x ^= (x << 1) ^ (x & 0x80 ? 0x11b : 0);
        x &= 0xff;
    }
    for (var a = 0; a < 256; a++) {
        var inv = a ? pow[255 - log[a]] : 0;
        var s = inv ^ (inv << 1) ^ (inv << 2) ^ (inv << 3) ^ (inv << 4);
        s = (s ^ (s >> 8) ^ 0x63) & 0xff;
        sbox[a] = s;
        var s2 = ((s << 1) ^ (s & 0x80 ? 0x11b : 0)) & 0xff;
        var s3 = s2 ^ s;
        var t = (s2 << 24) | (s << 16) | (s << 8) | s3;
        t0[a] = t;
        t1[a] = (t >>> 8) | (t << 24);
        t2[a] = (t >>> 16) | (t << 16);
        t3[a] = (t >>> 24) | (t << 8);
    }
    SBOX = sbox;
    T0 = t0;
    T1 = t1;
    T2 = t2;
    T3 = t3;
}

/** The 44 round-key words of a 16-byte key */
function expand(key: Uint8Array): Int32Array {
    if (!SBOX) {
        tables();
    }
    var s = SBOX as Uint8Array;
    var w = new Int32Array(44);
    for (var i = 0; i < 4; i++) {
        w[i] = word(key, i * 4);
    }
    for (var j = 4, rcon = 1; j < 44; j++) {
        var t = w[j - 1];
        if (j % 4 === 0) {
            t = ((s[(t >>> 16) & 0xff] << 24) | (s[(t >>> 8) & 0xff] << 16) | (s[t & 0xff] << 8) | s[t >>> 24]) ^ (rcon << 24);
            rcon = ((rcon << 1) ^ (rcon & 0x80 ? 0x11b : 0)) & 0xff;
        }
        w[j] = w[j - 4] ^ t;
    }
    return w;
}

/** The big-endian word at b[at] */
function word(b: Uint8Array, at: number): number {
    return (b[at] << 24) | (b[at + 1] << 16) | (b[at + 2] << 8) | b[at + 3];
}

/** data encrypted or decrypted with AES-128-CTR (key: 16 bytes; counter: the first 16-byte counter block), as a new
 * array. One loop with nothing called and nothing made per block: the counter and the block's state are four words
 * each in variables, a block's 16 bytes are written straight out. An account's player response
 * is hundreds of KB, decrypted on the page's thread at each signed-in start (onesie.ts) */
export function aesCtr(key: Uint8Array, counter: Uint8Array, data: Uint8Array): Uint8Array {
    var w = expand(key);
    var s = SBOX as Uint8Array;
    var t0 = T0;
    var t1 = T1;
    var t2 = T2;
    var t3 = T3;
    var c0 = word(counter, 0);
    var c1 = word(counter, 4);
    var c2 = word(counter, 8);
    var c3 = word(counter, 12);
    var n = data.length;
    var whole = n - (n % 16);
    var out = new Uint8Array(n);
    for (var at = 0; at < n; at += 16) {
        var a = c0 ^ w[0];
        var b = c1 ^ w[1];
        var c = c2 ^ w[2];
        var d = c3 ^ w[3];
        for (var k = 4; k < 40; k += 4) {
            var a2 = t0[a >>> 24] ^ t1[(b >>> 16) & 0xff] ^ t2[(c >>> 8) & 0xff] ^ t3[d & 0xff] ^ w[k];
            var b2 = t0[b >>> 24] ^ t1[(c >>> 16) & 0xff] ^ t2[(d >>> 8) & 0xff] ^ t3[a & 0xff] ^ w[k + 1];
            var c4 = t0[c >>> 24] ^ t1[(d >>> 16) & 0xff] ^ t2[(a >>> 8) & 0xff] ^ t3[b & 0xff] ^ w[k + 2];
            d = t0[d >>> 24] ^ t1[(a >>> 16) & 0xff] ^ t2[(b >>> 8) & 0xff] ^ t3[c & 0xff] ^ w[k + 3];
            a = a2;
            b = b2;
            c = c4;
        }
        // The key stream's four words (the last round has no mixing: the S-box alone)
        var k0 = ((s[a >>> 24] << 24) | (s[(b >>> 16) & 0xff] << 16) | (s[(c >>> 8) & 0xff] << 8) | s[d & 0xff]) ^ w[40];
        var k1 = ((s[b >>> 24] << 24) | (s[(c >>> 16) & 0xff] << 16) | (s[(d >>> 8) & 0xff] << 8) | s[a & 0xff]) ^ w[41];
        var k2 = ((s[c >>> 24] << 24) | (s[(d >>> 16) & 0xff] << 16) | (s[(a >>> 8) & 0xff] << 8) | s[b & 0xff]) ^ w[42];
        var k3 = ((s[d >>> 24] << 24) | (s[(a >>> 16) & 0xff] << 16) | (s[(b >>> 8) & 0xff] << 8) | s[c & 0xff]) ^ w[43];
        if (at < whole) {
            // (a byte array keeps the low 8 bits of what is stored)
            out[at] = data[at] ^ (k0 >>> 24);
            out[at + 1] = data[at + 1] ^ (k0 >>> 16);
            out[at + 2] = data[at + 2] ^ (k0 >>> 8);
            out[at + 3] = data[at + 3] ^ k0;
            out[at + 4] = data[at + 4] ^ (k1 >>> 24);
            out[at + 5] = data[at + 5] ^ (k1 >>> 16);
            out[at + 6] = data[at + 6] ^ (k1 >>> 8);
            out[at + 7] = data[at + 7] ^ k1;
            out[at + 8] = data[at + 8] ^ (k2 >>> 24);
            out[at + 9] = data[at + 9] ^ (k2 >>> 16);
            out[at + 10] = data[at + 10] ^ (k2 >>> 8);
            out[at + 11] = data[at + 11] ^ k2;
            out[at + 12] = data[at + 12] ^ (k3 >>> 24);
            out[at + 13] = data[at + 13] ^ (k3 >>> 16);
            out[at + 14] = data[at + 14] ^ (k3 >>> 8);
            out[at + 15] = data[at + 15] ^ k3;
        } else {
            // (the last block where the length is no multiple of 16; >>, not >>>: the byte stored is the same and
            // the value stays a small integer for the old engine)
            for (var j = 0; at + j < n; j++) {
                out[at + j] = data[at + j] ^ ((j < 4 ? k0 : j < 8 ? k1 : j < 12 ? k2 : k3) >> (24 - (j & 3) * 8));
            }
        }
        // The next counter: the block counted up by one, big-endian
        c3 = (c3 + 1) | 0;
        if (c3 === 0) {
            c2 = (c2 + 1) | 0;
            if (c2 === 0) {
                c1 = (c1 + 1) | 0;
                if (c1 === 0) {
                    c0 = (c0 + 1) | 0;
                }
            }
        }
    }
    return out;
}
