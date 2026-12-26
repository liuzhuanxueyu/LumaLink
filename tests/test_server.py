#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
LumaLink —— 接口级集成测试（仅用标准库）。
同一套用例可分别打到 Java 核心服务器与 Node PC 服务器：
    python tests/test_server.py --port 8989 --code TEST
    python tests/test_server.py --port 8989 --code TEST --root <服务器收件目录>   # 额外做磁盘级断言
"""
import argparse
import hashlib
import http.client
import json
import os
import socket
import sys
import time
import urllib.parse

PASS = 0
FAIL = 0
FAILURES = []


def check(label, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS", label)
    else:
        FAIL += 1
        FAILURES.append(label + (" :: " + str(detail) if detail else ""))
        print("  FAIL", label, "::", detail)


class Client:
    def __init__(self, host, port, code):
        self.host = host
        self.port = port
        self.code = code

    def raw(self, method, target, body=None, headers=None, timeout=60):
        conn = http.client.HTTPConnection(self.host, self.port, timeout=timeout)
        try:
            conn.request(method, target, body=body, headers=headers or {})
            resp = conn.getresponse()
            data = resp.read()
            return resp.status, dict((k.lower(), v) for k, v in resp.getheaders()), data
        finally:
            conn.close()

    def api(self, method, path, params=None, body=None, headers=None, auth="query", timeout=60):
        params = dict(params or {})
        h = dict(headers or {})
        if auth == "query":
            params["k"] = self.code
        elif auth == "header":
            h["X-Code"] = self.code
        elif auth == "cookie":
            h["Cookie"] = "kc=" + self.code
        target = path + ("?" + urllib.parse.urlencode(params) if params else "")
        return self.raw(method, target, body=body, headers=h, timeout=timeout)

    def api_json(self, method, path, params=None, body=None, headers=None, auth="query"):
        st, hd, data = self.api(method, path, params, body, headers, auth)
        try:
            js = json.loads(data.decode("utf-8"))
        except Exception:
            js = None
        return st, hd, js, data

    def upload(self, name, data, auth="query"):
        return self.api_json("POST", "/api/upload", params={"name": name}, body=data, auth=auth,
                             headers={"Content-Type": "application/octet-stream"})

    def files(self):
        st, hd, js, _ = self.api_json("GET", "/api/files")
        assert st == 200 and js and js.get("ok"), (st, js)
        return js["files"]

    def find(self, name):
        for f in self.files():
            if f["name"] == name:
                return f
        return None


def raw_http(host, port, payload, read_reply=True, timeout=5):
    s = socket.create_connection((host, port), timeout=timeout)
    try:
        s.sendall(payload)
        if not read_reply:
            return b""
        s.settimeout(timeout)
        chunks = []
        try:
            while True:
                b = s.recv(65536)
                if not b:
                    break
                chunks.append(b)
        except socket.timeout:
            pass
        return b"".join(chunks)
    finally:
        s.close()


def run(c):
    unique = str(int(time.time() * 1000))[-8:]

    print("[1] 静态页与免鉴权入口")
    st, hd, data = c.api("GET", "/", auth="none")
    check("GET / -> 200", st == 200, st)
    check("GET / 是 html", "text/html" in hd.get("content-type", ""), hd.get("content-type"))
    check("GET / 含标题", "LumaLink" in data.decode("utf-8", "ignore"))
    st, hd, data = c.api("GET", "/qr.js", auth="none")
    check("GET /qr.js -> 200", st == 200, st)
    check("GET /qr.js 是 js", "javascript" in hd.get("content-type", ""), hd.get("content-type"))
    st, hd, data = c.api("GET", "/favicon.ico", auth="none")
    check("GET /favicon.ico -> 204", st == 204, st)

    print("[2] 鉴权")
    st, hd, js, _ = c.api_json("GET", "/api/files", auth="none")
    check("缺连接码 -> 401", st == 401 and js and js.get("error") == "auth_required", (st, js))
    st, hd, js, _ = c.api_json("GET", "/api/files", params={"k": "WRONG"}, auth="none")
    check("错连接码 -> 401", st == 401, st)
    st, hd, js, _ = c.api_json("GET", "/api/info", auth="header")
    check("X-Code 头鉴权", st == 200 and js and js.get("ok") is True, (st, js))
    st, hd, js, _ = c.api_json("GET", "/api/info", auth="cookie")
    check("Cookie kc 鉴权", st == 200 and js and js.get("ok") is True, (st, js))
    check("info 含 name/version/platform", js and js.get("name") and js.get("version") and js.get("platform"), js)

    print("[3] 上传 / 列表 / 下载 往返（中文名 + 随机二进制）")
    cname = "测试 视频 (1)_" + unique + ".mp4"
    payload = os.urandom(300 * 1024 + 17)
    st, hd, js, _ = c.upload(cname, payload)
    check("上传返回 200 ok", st == 200 and js and js.get("ok") is True, (st, js))
    finfo = (js or {}).get("file") or {}
    check("返回文件名原样保留", finfo.get("name") == cname, finfo.get("name"))
    check("ID = md5(文件名)", finfo.get("id") == hashlib.md5(cname.encode("utf-8")).hexdigest(), finfo.get("id"))
    check("size 一致", finfo.get("size") == len(payload), finfo.get("size"))
    check("kind=video", finfo.get("kind") == "video", finfo.get("kind"))
    check("文件出现在列表", c.find(cname) is not None)
    fid = finfo["id"]
    st, hd, data = c.api("GET", "/api/download", params={"id": fid})
    check("下载 -> 200", st == 200, st)
    check("下载内容一致", hashlib.sha256(data).hexdigest() == hashlib.sha256(payload).hexdigest())
    cd = hd.get("content-disposition", "")
    check("Content-Disposition 含 filename*", "filename*=UTF-8''" in cd and urllib.parse.quote(cname) in cd, cd)
    check("下载含 Accept-Ranges", hd.get("accept-ranges") == "bytes", hd.get("accept-ranges"))
    check("下载含 nosniff", hd.get("x-content-type-options") == "nosniff", hd.get("x-content-type-options"))

    print("[4] 重名自动改名")
    dname = "dup_" + unique + ".txt"
    for i, content in enumerate([b"first", b"second", b"third"]):
        st, hd, js, _ = c.upload(dname, content)
        check("重名上传 #%d ok" % (i + 1), st == 200 and js.get("ok") is True, (st, js))
    expected = [dname, dname[:-4] + " (1).txt", dname[:-4] + " (2).txt"]
    for n in expected:
        f = c.find(n)
        check("存在 " + n, f is not None, [x["name"] for x in c.files() if x["name"].startswith("dup_")])
    f0, f1, f2 = c.find(expected[0]), c.find(expected[1]), c.find(expected[2])
    contents = []
    for f in (f0, f1, f2):
        st, hd, data = c.api("GET", "/api/download", params={"id": f["id"]})
        contents.append(data)
    check("重名三份内容分别为 first/second/third", contents == [b"first", b"second", b"third"], contents)

    print("[5] 文件名清洗与安全")
    st, hd, js, _ = c.upload("../../evil_" + unique + ".txt", b"x")
    check("路径穿越被剥掉目录", st == 200 and js["file"]["name"] == "evil_%s.txt" % unique, (st, js))
    check("列表里无斜杠文件名", all("/" not in f["name"] and "\\" not in f["name"] for f in c.files()))
    st, hd, js, _ = c.upload("..\\..\\win_" + unique + ".txt", b"x")
    check("反斜杠穿越被剥掉", st == 200 and js["file"]["name"] == "win_%s.txt" % unique, (st, js))
    st, hd, js, _ = c.upload('a<b>c:"d|e?f*_' + unique + '.txt', b"x")
    check("非法字符替换为下划线", st == 200 and js["file"]["name"] == "a_b_c__d_e_f__%s.txt" % unique, (st, js))
    st, hd, js, _ = c.upload("CON_" + unique + ".txt", b"x")
    check("普通名字不受保留名影响", st == 200, (st, js))
    st, hd, js, _ = c.upload("CON.txt", b"x")
    check("Windows 保留名加前缀", st == 200 and js["file"]["name"].startswith("_CON"), (st, js))
    st, hd, js, _ = c.upload("...", b"x")
    check("纯点名回退为 file", st == 200 and js["file"]["name"].startswith("file"), (st, js))
    long_name = "长" * 300 + "_" + unique + ".mp4"
    st, hd, js, _ = c.upload(long_name, b"x")
    saved = js["file"]["name"] if st == 200 and js and js.get("ok") else ""
    check("超长名被截断且保留扩展名", st == 200 and saved.endswith(".mp4") and len(saved.encode("utf-8")) <= 180, (st, saved[:20], len(saved.encode("utf-8"))))
    st, hd, js, _ = c.upload("   ", b"x")
    check("空白名 -> 400", st == 400 and js.get("error") == "missing_name", (st, js))
    st, hd, js, _ = c.api_json("POST", "/api/upload", body=b"x")  # 无 name
    check("缺 name 参数 -> 400", st == 400 and js.get("error") == "missing_name", (st, js))
    st, hd, js, _ = c.api_json("POST", "/api/upload", params={"name": "a+b c_" + unique + ".txt"}, body=b"plus")
    check("query 里 + 与 %2B 正确解码", st == 200 and js["file"]["name"] == "a+b c_%s.txt" % unique, (st, js))

    print("[6] 空文件与分块传输")
    ename = "empty_" + unique + ".txt"
    st, hd, js, _ = c.upload(ename, b"")
    check("0 字节上传 ok", st == 200 and js["file"]["size"] == 0, (st, js))
    eid = js["file"]["id"]
    st, hd, data = c.api("GET", "/api/download", params={"id": eid})
    check("0 字节下载 200 且长度为 0", st == 200 and data == b"" and hd.get("content-length") == "0", (st, hd.get("content-length")))
    st, hd, js, _ = c.api_json("GET", "/api/download", params={"id": eid}, headers={"Range": "bytes=0-0"})
    check("0 字节文件 Range -> 416", st == 416, st)

    chunk_data = ("chunked-body-" + unique + "-" + "x" * 5000).encode()
    req = (
        "POST /api/upload?k=" + c.code + "&name=" + urllib.parse.quote("chunked_" + unique + ".txt") + " HTTP/1.1\r\n"
        "Host: test\r\n"
        "Transfer-Encoding: chunked\r\n"
        "Content-Type: application/octet-stream\r\n"
        "\r\n"
    ).encode() + b"".join([
        ("%x\r\n" % 10).encode() + chunk_data[:10] + b"\r\n",
        ("%x\r\n" % (len(chunk_data) - 10)).encode() + chunk_data[10:] + b"\r\n",
        b"0\r\n\r\n",
    ])
    reply = raw_http(c.host, c.port, req)
    check("chunked 上传 200", b"HTTP/1.1 200" in reply[:20], reply[:80])
    f = c.find("chunked_%s.txt" % unique)
    check("chunked 文件已保存", f is not None)
    if f:
        st, hd, data = c.api("GET", "/api/download", params={"id": f["id"]})
        check("chunked 内容一致", data == chunk_data, (len(data), len(chunk_data)))

    print("[7] Range 下载")
    rname = "range_" + unique + ".bin"
    rdata = bytes((i * 7 + 3) % 256 for i in range(1000))
    st, hd, js, _ = c.upload(rname, rdata)
    rid = js["file"]["id"]
    st, hd, data = c.api("GET", "/api/download", params={"id": rid}, headers={"Range": "bytes=10-19"})
    check("bytes=10-19 -> 206", st == 206, st)
    check("bytes=10-19 内容", data == rdata[10:20], data)
    check("Content-Range 头", hd.get("content-range") == "bytes 10-19/1000", hd.get("content-range"))
    st, hd, data = c.api("GET", "/api/download", params={"id": rid}, headers={"Range": "bytes=990-"})
    check("bytes=990- -> 后 10 字节", st == 206 and data == rdata[990:], (st, len(data)))
    st, hd, data = c.api("GET", "/api/download", params={"id": rid}, headers={"Range": "bytes=-5"})
    check("bytes=-5 -> 最后 5 字节", st == 206 and data == rdata[-5:], (st, data))
    st, hd, data = c.api("GET", "/api/download", params={"id": rid}, headers={"Range": "bytes=0-99999"})
    check("结束越界自动收敛到末尾", st == 206 and data == rdata and hd.get("content-range") == "bytes 0-999/1000", (st, hd.get("content-range")))
    st, hd, js, _ = c.api_json("GET", "/api/download", params={"id": rid}, headers={"Range": "bytes=5000-6000"})
    check("起点越界 -> 416", st == 416 and js and js.get("error") == "range_not_satisfiable" and hd.get("content-range") == "bytes */1000", (st, hd.get("content-range")))
    st, hd, js, _ = c.api_json("GET", "/api/download", params={"id": rid}, headers={"Range": "bytes=abc"})
    check("非法 Range -> 416", st == 416, st)
    st, hd, js, _ = c.api_json("GET", "/api/download", params={"id": rid}, headers={"Range": "items=0-5"})
    check("非 bytes 单位 -> 416", st == 416, st)

    print("[8] HEAD / 方法限制 / 404")
    st, hd, data = c.api("HEAD", "/api/download", params={"id": rid})
    check("HEAD 下载 -> 200 且无正文", st == 200 and data == b"" and hd.get("content-length") == "1000", (st, hd.get("content-length"), len(data)))
    st, hd, js, _ = c.api_json("GET", "/api/upload")
    check("GET /api/upload -> 405", st == 405 and js.get("error") == "method_not_allowed", (st, js))
    st, hd, js, _ = c.api_json("POST", "/api/files", body=b"")
    check("POST /api/files -> 405", st == 405, st)
    st, hd, js, _ = c.api_json("POST", "/api/download", params={"id": rid}, body=b"")
    check("POST /api/download -> 405", st == 405, st)
    st, hd, js, _ = c.api_json("GET", "/api/unknown")
    check("未知 API -> 404 JSON", st == 404 and js and js.get("error") == "not_found", (st, js))
    st, hd, data = c.api("GET", "/nope.txt")
    check("未知路径 -> 404", st == 404, st)
    st, hd, js, _ = c.api_json("GET", "/api/download", params={"id": "0" * 32})
    check("下载不存在 ID -> 404", st == 404, st)
    st, hd, js, _ = c.api_json("GET", "/api/download", params={"id": "../../etc/passwd"})
    check("下载 ID 传路径 -> 404", st == 404, st)

    print("[9] 删除")
    st, hd, js, _ = c.api_json("POST", "/api/delete", params={"id": rid})
    check("删除 -> 200", st == 200 and js.get("ok") is True, (st, js))
    check("删除后不在列表", c.find(rname) is None)
    st, hd, js, _ = c.api_json("POST", "/api/delete", params={"id": rid})
    check("再删 -> 404", st == 404, st)
    st, hd, js, _ = c.api_json("POST", "/api/delete")
    check("缺 id -> 400", st == 400 and js.get("error") == "missing_id", (st, js))

    print("[10] 大文件流式传输完整性（3 MB）")
    bname = "big_" + unique + ".bin"
    bdata = os.urandom(3 * 1024 * 1024 + 123)
    st, hd, js, _ = c.upload(bname, bdata)
    check("3MB 上传 ok", st == 200 and js["file"]["size"] == len(bdata), (st, js and js.get("error")))
    st, hd, data = c.api("GET", "/api/download", params={"id": js["file"]["id"]})
    check("3MB 下载 sha256 一致", hashlib.sha256(data).hexdigest() == hashlib.sha256(bdata).hexdigest())

    print("[11] 中途断开的上传不留下半成品")
    aname = "aborted_%s.bin" % unique
    req = (
        "POST /api/upload?k=" + c.code + "&name=" + urllib.parse.quote(aname) + " HTTP/1.1\r\n"
        "Host: test\r\nContent-Length: 500000\r\nContent-Type: application/octet-stream\r\n\r\n"
    ).encode() + b"A" * 1000
    raw_http(c.host, c.port, req, read_reply=False)
    time.sleep(0.6)
    check("半成品不出现在列表", c.find(aname) is None, [f["name"] for f in c.files() if f["name"].startswith("aborted_")])
    if c.root:
        leftovers = [n for n in os.listdir(c.root) if n.endswith(".part") or n.startswith(".")]
        check("磁盘无 .part 残留", leftovers == [], leftovers)

    print("[12] 收尾：清理本轮测试文件")
    deleted = 0
    for f in c.files():
        n = f["name"]
        if unique in n or n == "file" or n.startswith("file (") or n.startswith("_CON") or n.startswith("_aux"):
            st, hd, js, _ = c.api_json("POST", "/api/delete", params={"id": f["id"]})
            if st == 200:
                deleted += 1
    check("收尾删除成功数 > 0", deleted > 0, deleted)

    print()
    print("===== 结果: PASS=%d FAIL=%d =====" % (PASS, FAIL))
    if FAIL:
        for x in FAILURES:
            print("  FAILED:", x)
        return 1
    return 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int, default=8989)
    ap.add_argument("--code", default="TEST")
    ap.add_argument("--root", default="")
    args = ap.parse_args()
    c = Client(args.host, args.port, args.code)
    c.root = args.root
    sys.exit(run(c))


if __name__ == "__main__":
    main()