#!/usr/bin/env python3
"""
Static project checks and mirror logic verification for FanqieUploader.
Note: Full JVM/Gradle compilation requires JDK 17 + Android SDK (see GitHub Actions workflow).
"""

import io
import os
import re
import sys
import time
import hashlib
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# ── 1. Static checks on Android project ──────────────────────────────────────

def check_required_files():
    required = [
        "settings.gradle.kts",
        "build.gradle.kts",
        "gradle.properties",
        "gradle/wrapper/gradle-wrapper.properties",
        ".github/workflows/build-apk.yml",
        "app/build.gradle.kts",
        "app/proguard-rules.pro",
        "app/src/main/AndroidManifest.xml",
        "app/src/main/res/values/strings.xml",
        "app/src/main/res/values/themes.xml",
        "app/src/main/res/values-night/themes.xml",
        "app/src/main/res/xml/accessibility_service_config.xml",
        "app/src/main/res/xml/file_paths.xml",
        "app/src/main/res/drawable/ic_launcher_foreground.xml",
        "app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml",
        "app/src/test/java/com/fanqie/uploader/ChapterParserTest.kt",
        "docs/README.md",
        "docs/BUILD_AND_INSTALL.md",
        "docs/USER_GUIDE.md",
    ]
    missing = [p for p in required if not (ROOT / p).exists()]
    assert not missing, f"Missing required files: {missing}"
    print(f"[PASS] All {len(required)} required project files exist.")


def check_xml_well_formed():
    xml_files = sorted(ROOT.glob("app/src/main/**/*.xml"))
    assert xml_files, "No XML files found"
    for xf in xml_files:
        ET.parse(xf)
    print(f"[PASS] All {len(xml_files)} XML files are well-formed.")


def check_kotlin_static():
    kt_files = sorted(ROOT.glob("app/src/**/*.kt"))
    assert len(kt_files) >= 18, f"Expected >=18 Kotlin files, found {len(kt_files)}"

    forbidden_placeholders = [r"\bTODO\s*\(", r"NotImplementedError", r"fakeSuccess", r"simulateUpload"]
    errors = []

    for kf in kt_files:
        text = kf.read_text(encoding="utf-8")
        rel = kf.relative_to(ROOT)

        if not text.lstrip().startswith("package com.fanqie.uploader"):
            errors.append(f"{rel}: missing package declaration")

        for pat in forbidden_placeholders:
            if re.search(pat, text):
                errors.append(f"{rel}: forbidden placeholder pattern '{pat}' found")

        # Single-pass strip of comments, strings, and char literals so URLs like https:// aren't treated as comments
        token_re = re.compile(
            r'"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|/\*[\s\S]*?\*/|//[^\n]*'
        )
        def _replace_tok(m):
            s = m.group(0)
            if s.startswith('"""'):
                return '""'
            if s.startswith('"'):
                return '""'
            if s.startswith("'"):
                return "''"
            return ''
        cleaned = token_re.sub(_replace_tok, text)
        if cleaned.count('{') != cleaned.count('}'):
            errors.append(f"{rel}: unbalanced braces {{={cleaned.count('{')} }}={cleaned.count('}')}")
        if cleaned.count('(') != cleaned.count(')'):
            errors.append(f"{rel}: unbalanced parens (={cleaned.count('(')} )={cleaned.count(')')}")

    # Safety invariant checks
    web_bridge = (ROOT / "app/src/main/java/com/fanqie/uploader/upload/FanqieWebBridge.kt").read_text("utf-8")
    assert "forbidden" in web_bridge and "立即发布" in web_bridge, "Missing publish guard in FanqieWebBridge"
    a11y = (ROOT / "app/src/main/java/com/fanqie/uploader/upload/FanqieAccessibilityService.kt").read_text("utf-8")
    assert "publishForbiddenKeywords" in a11y, "Missing publish guard in AccessibilityService"
    ctrl = (ROOT / "app/src/main/java/com/fanqie/uploader/upload/UploadController.kt").read_text("utf-8")
    assert "draftOnly = true" in ctrl, "Missing draftOnly enforcement in UploadController"

    assert not errors, "Kotlin static errors:\n  " + "\n  ".join(errors)
    print(f"[PASS] All {len(kt_files)} Kotlin files passed static checks & safety invariants.")


# ── 2. Mirror logic tests (matching Kotlin regexes & algorithms) ──────────────

DIGIT_MAP = {
    '零': 0, '〇': 0, '一': 1, '壹': 1, '二': 2, '两': 2, '贰': 2,
    '三': 3, '叁': 3, '四': 4, '肆': 4, '五': 5, '伍': 5,
    '六': 6, '陆': 6, '七': 7, '柒': 7, '八': 8, '捌': 8, '九': 9, '玖': 9
}
UNIT_MAP = {'十': 10, '拾': 10, '百': 100, '佰': 100, '千': 1000, '仟': 1000, '万': 10000}

def parse_cn_num(raw):
    if not raw or not raw.strip():
        return None
    s = raw.strip()
    if s.isdigit():
        return int(s)
    total, section, current = 0, 0, 0
    for ch in s:
        if ch in DIGIT_MAP:
            current = DIGIT_MAP[ch]
        elif ch == '万':
            section = 1 if (section == 0 and current == 0) else section + current
            total += section * 10000
            section = 0
            current = 0
        elif ch in UNIT_MAP:
            if current == 0:
                current = 1
            section += current * UNIT_MAP[ch]
            current = 0
        else:
            return None
    res = total + section + current
    return res if (res > 0 or s in ('零', '〇')) else None


VOL_RE = re.compile(r'^\s*(?:#{1,3}\s*)?(第[0-9零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+[卷部篇集])(?:\s*[:：\-—·、.\s]\s*(.*))?$')
STD_RE = re.compile(r'^\s*(?:#{1,4}\s*)?(?:第([0-9零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)[章节回])\s*[:：\-—·、.\s]*\s*(.*)$')
SPEC_RE = re.compile(r'^\s*(?:#{1,4}\s*)?(序章|序言|楔子|引子|前言|尾声|终章|大结局|后记|感言|作者的话|番外(?:[0-9一二三四五六七八九十百零〇]+)?)\s*[:：\-—·、.\s]*\s*(.*)$')


def parse_chapters(text, custom_re=None):
    lines = text.replace("\r\n", "\n").replace("\r", "\n").split("\n")
    chapters = []
    cur_vol, cur_num, cur_title, body_lines, started = "", None, "", [], False

    def flush():
        nonlocal body_lines
        s = next((i for i, l in enumerate(body_lines) if l.strip()), -1)
        if s >= 0:
            e = max(i for i, l in enumerate(body_lines) if l.strip())
            body = "\n".join(body_lines[s:e + 1])
        else:
            body = ""
        if started or body.strip():
            chapters.append({
                "volume": cur_vol,
                "number": cur_num,
                "title": cur_title.strip(),
                "body": body,
                "hash": hashlib.sha256(re.sub(r'[ \t\u3000]+', '', body).strip().encode('utf-8')).hexdigest(),
            })
        body_lines = []

    for line in lines:
        t = line.strip()
        if not t:
            if started or body_lines:
                body_lines.append(line)
            continue
        can_be_header = len(t) <= 80 and not t.startswith(('“', '"', '「')) and t[-1] not in ('。', '，', '；')
        if can_be_header:
            vm = VOL_RE.match(t)
            if vm:
                if started:
                    flush()
                    started = False
                    cur_num = None
                    cur_title = ""
                elif any(l.strip() for l in body_lines):
                    cur_title = "简介与前言"
                    flush()
                cur_vol = (vm.group(1) + (" " + vm.group(2).strip() if vm.group(2) else "")).strip()
                continue
            sm = STD_RE.match(t)
            if sm:
                if started:
                    flush()
                started = True
                cur_num = parse_cn_num(sm.group(1))
                cur_title = sm.group(2).strip() or t
                continue
            spm = SPEC_RE.match(t)
            if spm:
                if started:
                    flush()
                started = True
                cur_num = None
                rest = spm.group(2).strip()
                cur_title = f"{spm.group(1)} {rest}".strip() if rest else spm.group(1)
                continue
            if custom_re:
                cm = custom_re.match(t)
                if cm:
                    if started:
                        flush()
                    started = True
                    cur_num = parse_cn_num(cm.group(1))
                    cur_title = cm.group(2).strip() or t
                    continue
        body_lines.append(line)
    flush()
    return chapters


def test_simulated_novel():
    sample = "\n".join([
        "第一卷 初入云州",
        "",
        "序章 旧信",
        "清晨的雾气笼罩着老城，石板路上静悄悄的。",
        "",
        "第一章 黎明钟声",
        "第一段正文，保留标点：“你好！”",
        "第二段继续描写细节。",
        "",
        "第002章 遗忘的档案室",
        "这里是第二章的内容，完全独立。",
        "",
        "第4章 缺失三号测试",
        "这里是重复内容。",
        "",
        "第4章 重复章节测试",
        "这里是重复内容。",
        "",
        "番外一 雾夜独白",
        "番外正文。",
        "",
        "终章 归途",
        "故事落幕。",
        "",
        "第5章 空章节测试",
    ])
    chs = parse_chapters(sample)
    assert len(chs) == 8, f"Expected 8 chapters, got {len(chs)}: {chs}"
    assert chs[0]["volume"] == "第一卷 初入云州" and chs[0]["title"] == "序章 旧信"
    assert chs[1]["number"] == 1 and chs[1]["title"] == "黎明钟声"
    assert "“你好！”" in chs[1]["body"] and "\n" in chs[1]["body"]
    assert chs[2]["number"] == 2

    # Missing chapter detection (1, 2, 4, 5 -> 3 missing)
    nums = sorted({c["number"] for c in chs if c["number"] is not None})
    missing = [n for n in range(nums[0], nums[-1] + 1) if n not in nums]
    assert missing == [3], f"Expected missing [3], got {missing}"

    # Duplicate hash detection
    hashes = [c["hash"] for c in chs if c["body"].strip()]
    assert len(hashes) > len(set(hashes)), "Expected duplicate hash detection"

    # Empty chapter detection
    assert chs[-1]["body"].strip() == "", "Expected last chapter to be empty"

    # GBK encoding round-trip
    gbk_bytes = sample.encode("gbk")
    decoded = gbk_bytes.decode("gb18030")
    assert decoded == sample, "GBK decode round-trip failed"

    # Custom rule
    custom_text = "[01] 开端\n正文一。\n[02] 转折\n正文二。"
    c_chs = parse_chapters(custom_text, custom_re=re.compile(r'^\s*\[(\d+)\]\s*(.*)$'))
    assert len(c_chs) == 2 and c_chs[0]["number"] == 1 and c_chs[1]["title"] == "转折"

    # DOCX extraction sanity check
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as zf:
        zf.writestr(
            "word/document.xml",
            '<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">'
            '<w:body><w:p><w:r><w:t>第一章 DOCX测试</w:t></w:r></w:p>'
            '<w:p><w:r><w:t>段落内容保留标点！</w:t></w:r></w:p></w:body></w:document>'
        )
    buf.seek(0)
    with zipfile.ZipFile(buf, "r") as zf:
        xml_bytes = zf.read("word/document.xml")
    root = ET.fromstring(xml_bytes)
    extracted = "\n".join("".join(p.itertext()) for p in root.iter() if p.tag.endswith("}p"))
    d_chs = parse_chapters(extracted)
    assert len(d_chs) == 1 and d_chs[0]["number"] == 1 and "段落内容保留标点！" in d_chs[0]["body"]

    print("[PASS] Simulated novel tests (volumes/special/missing/dup/empty/GBK/custom/DOCX).")


def test_million_word_scale():
    t0 = time.time()
    parts = []
    para = "清晨的风穿过街巷，带着远处山谷的凉意，林澈收起手里的记录本继续往前走。" * 25  # ~800 chars
    for i in range(1, 501):
        parts.append(f"第{i:03d}章 章节标题{i}\n{para}\n{para}\n{para}\n")
    big = "\n".join(parts)
    chs = parse_chapters(big)
    dt = time.time() - t0
    assert len(chs) == 500, f"Expected 500 chapters, got {len(chs)}"
    assert len(big) > 1_200_000
    print(f"[PASS] Million-word stress test: {len(big):,} chars -> {len(chs)} chapters in {dt:.3f}s.")


def test_real_workspace_chapters_readonly():
    novel_dir = Path("/root/workspace/幻世纪元_玖璃纪事")
    if not novel_dir.exists():
        print("[SKIP] Workspace novel folder not present.")
        return
    md_files = sorted(novel_dir.glob("第*.md"))
    if not md_files:
        print("[SKIP] No chapter md files found.")
        return
    parsed_count = 0
    total_chars = 0
    for f in md_files:
        text = f.read_text(encoding="utf-8")
        total_chars += len(text)
        chs = parse_chapters(text)
        if chs:
            parsed_count += 1
    print(f"[PASS] Read-only check on real workspace chapters: {parsed_count}/{len(md_files)} files parsed ({total_chars:,} chars).")


if __name__ == "__main__":
    check_required_files()
    check_xml_well_formed()
    check_kotlin_static()
    test_simulated_novel()
    test_million_word_scale()
    test_real_workspace_chapters_readonly()
    print("\nALL CHECKS PASSED.")
