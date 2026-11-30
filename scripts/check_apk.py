import io
import struct
import sys
import zipfile

with zipfile.ZipFile(sys.argv[1]) as z:
    assert z.testzip() is None, "Corrupt APK archive"
    names = set(z.namelist())
    expected = {"AndroidManifest.xml", "classes.dex", "lib/arm64-v8a/libclipwhisper.so",
                "lib/arm64-v8a/libclipeditor.so", "lib/arm64-v8a/libonnxruntime.so",
                "lib/arm64-v8a/libffmpeg.so", "lib/arm64-v8a/libc++_shared.so"}
    assert expected <= names, f"Missing: {expected-names}"
    payloads = {"libffmpeg.zip.so", "libpython.zip.so"}
    for name in sorted(names):
        if not name.startswith("lib/arm64-v8a/") or not name.endswith(".so"):
            continue
        data = z.read(name)
        if name.rsplit("/", 1)[-1] in payloads:
            # yt-dlp Android uses .so filenames to distribute compressed assets.
            # Verify the container instead of interpreting it as executable ELF.
            with zipfile.ZipFile(io.BytesIO(data)) as payload:
                assert payload.namelist(), f"Empty embedded payload: {name}"
                assert payload.testzip() is None, f"Corrupt embedded payload: {name}"
            print(f"Verified embedded ZIP payload: {name}")
            continue
        assert data[:6] == b"\x7fELF\x02\x01", f"Not little-endian 64-bit ELF: {name}"
        assert struct.unpack_from("<H", data, 18)[0] == 183, f"Not ARM64: {name}"
        phoff = struct.unpack_from("<Q", data, 32)[0]
        size, count = struct.unpack_from("<HH", data, 54)
        for i in range(count):
            typ, flags, off, vaddr, paddr, filesz, memsz, align = struct.unpack_from(
                "<IIQQQQQQ", data, phoff+i*size)
            if typ == 1 and align < 16384:
                print(f"WARNING: verify 16K compatibility: {name}")
                break
    print("APK integrity, embedded payloads, required libraries and ARM64 verified.")
