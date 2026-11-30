import sys,zipfile,struct
with zipfile.ZipFile(sys.argv[1]) as z:
    assert z.testzip() is None
    names=set(z.namelist())
    expected={"AndroidManifest.xml","classes.dex","lib/arm64-v8a/libclipwhisper.so","lib/arm64-v8a/libclipeditor.so","lib/arm64-v8a/libonnxruntime.so","lib/arm64-v8a/libffmpeg.so"}
    assert expected <= names, f"Missing: {expected-names}"
    for name in sorted(names):
        if not name.startswith("lib/arm64-v8a/") or not name.endswith(".so"):
            continue
        elf=z.read(name)
        assert elf[:6]==b"\x7fELF\x02\x01" and struct.unpack_from("<H",elf,18)[0]==183,name
        phoff=struct.unpack_from("<Q",elf,32)[0]
        size,count=struct.unpack_from("<HH",elf,54)
        for i in range(count):
            typ,flags,off,vaddr,paddr,filesz,memsz,align=struct.unpack_from("<IIQQQQQQ",elf,phoff+i*size)
            if typ==1 and align<16384:
                print(f"WARNING: verify 16K compatibility: {name}")
                break
    print("APK integrity, required libraries, ARM64 verified.")
