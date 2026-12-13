/* BlogDeck 离线预览渲染器（T2.5）
 *
 * 全部资源都在 APK 里（markdown-it / KaTeX / 自带小高亮器），断网可用。
 * 入口：window.renderDoc(markdownText)，由 Kotlin 的 evaluateJavascript 调用。
 *
 * 覆盖站点用到的语法：标题、粗斜体、行内/围栏代码、表格、引用、列表、
 * `:spoiler[]`、`:::note|tip|important|warning|caution`、`$行内公式$` 与 `$$块级公式$$`。
 */
(function () {
  "use strict";

  var ADMONITION_TITLES = {
    note: "NOTE",
    tip: "TIP",
    important: "IMPORTANT",
    warning: "WARNING",
    caution: "CAUTION"
  };

  var md = window.markdownit({
    html: false,
    linkify: true,
    breaks: false,
    typographer: false
  });

  // ---------- :spoiler[内联文字] ----------
  md.inline.ruler.before("link", "spoiler", function (state, silent) {
    var start = state.pos;
    if (!state.src.startsWith(":spoiler[", start)) return false;
    var depth = 1;
    var i = start + 9;
    while (i < state.src.length) {
      var ch = state.src[i];
      if (ch === "\n") return false;
      if (ch === "[") depth++;
      else if (ch === "]") {
        depth--;
        if (depth === 0) break;
      }
      i++;
    }
    if (depth !== 0) return false;
    if (!silent) {
      var inner = state.src.slice(start + 9, i);
      var open = state.push("spoiler_open", "span", 1);
      open.attrSet("class", "spoiler");
      // 内层直接解析进当前 token 流：push 一个 "inline" 子 token 的话，
      // markdown-it 的 renderer 没有对应规则，会退化成 renderToken 输出 "<>"。
      state.md.inline.parse(inner, state.md, state.env, state.tokens);
      state.push("spoiler_close", "span", -1);
    }
    state.pos = i + 1;
    return true;
  });

  // ---------- :::note 之类 ----------
  md.block.ruler.before("fence", "admonition", function (state, startLine, endLine, silent) {
    var pos = state.bMarks[startLine] + state.tShift[startLine];
    var max = state.eMarks[startLine];
    var line = state.src.slice(pos, max).trim();
    var m = /^:::\s*([A-Za-z][\w-]*)\s*$/.exec(line);
    if (!m) return false;
    if (silent) return true;

    var type = m[1].toLowerCase();
    if (!ADMONITION_TITLES[type]) return false;

    var nextLine = startLine + 1;
    var found = false;
    for (; nextLine < endLine; nextLine++) {
      var p = state.bMarks[nextLine] + state.tShift[nextLine];
      var mx = state.eMarks[nextLine];
      if (state.src.slice(p, mx).trim() === ":::") {
        found = true;
        break;
      }
    }
    var innerEnd = found ? nextLine : endLine;

    var open = state.push("html_block", "", 0);
    open.content =
      '<div class="admonition ' + type + '"><p class="admonition-title">' + ADMONITION_TITLES[type] + "</p>";
    open.map = [startLine, innerEnd];

    state.md.block.tokenize(state, startLine + 1, innerEnd);

    var close = state.push("html_block", "", 0);
    close.content = "</div>";
    close.map = [innerEnd, found ? innerEnd + 1 : innerEnd];

    state.line = found ? Math.min(innerEnd + 1, endLine) : endLine;
    return true;
  });

  // ---------- 数学公式 ----------
  function renderMath(src, displayMode) {
    try {
      return window.katex.renderToString(src, {
        throwOnError: false,
        displayMode: displayMode,
        strict: false,
        output: "html"
      });
    } catch (e) {
      return '<code class="math-broken">' + escapeHtml(src) + "</code>";
    }
  }

  md.block.ruler.before("fence", "math_block", function (state, startLine, endLine, silent) {
    var pos = state.bMarks[startLine] + state.tShift[startLine];
    var max = state.eMarks[startLine];
    var line = state.src.slice(pos, max).trim();
    if (!line.startsWith("$$")) return false;

    var body = "";
    var nextLine = startLine;
    if (line.length > 4 && line.endsWith("$$")) {
      body = line.slice(2, -2);
      if (!silent) {
        var t0 = state.push("math_block", "div", 0);
        t0.content = renderMath(body, true);
        t0.map = [startLine, startLine + 1];
      }
      state.line = startLine + 1;
      return true;
    }
    var rest = line.slice(2);
    if (rest.length) body += rest + "\n";
    nextLine = startLine + 1;
    var closed = false;
    for (; nextLine < endLine; nextLine++) {
      var p = state.bMarks[nextLine] + state.tShift[nextLine];
      var mx = state.eMarks[nextLine];
      var l = state.src.slice(p, mx);
      if (l.trim().endsWith("$$")) {
        body += l.trim().replace(/\$\$$/, "");
        closed = true;
        break;
      }
      body += l + "\n";
    }
    if (!closed) return false;
    if (!silent) {
      var token = state.push("math_block", "div", 0);
      token.content = renderMath(body.trim(), true);
      token.map = [startLine, nextLine + 1];
    }
    state.line = nextLine + 1;
    return true;
  });

  md.inline.ruler.after("emphasis", "math_inline", function (state, silent) {
    var start = state.pos;
    if (state.src[start] !== "$") return false;
    if (state.src[start + 1] === "$") return false;
    var end = start + 1;
    while (end < state.src.length) {
      var ch = state.src[end];
      if (ch === "\n") return false;
      if (ch === "$") break;
      if (ch === "\\") end++;
      end++;
    }
    if (end >= state.src.length || state.src[end] !== "$") return false;
    var body = state.src.slice(start + 1, end);
    if (!body.trim()) return false;
    if (!silent) {
      var token = state.push("math_inline", "span", 0);
      token.content = renderMath(body, false);
    }
    state.pos = end + 1;
    return true;
  });

  md.renderer.rules.math_block = function (tokens, idx) {
    return '<div class="math-display">' + tokens[idx].content + "</div>\n";
  };
  md.renderer.rules.math_inline = function (tokens, idx) {
    return tokens[idx].content;
  };

  // ---------- 自带的小高亮器（不引入 shiki / prism，控制包体）----------
  var KEYWORDS = {
    js: "var let const function return if else for while switch case break continue new class extends this typeof instanceof try catch finally throw async await import export default from => null true false undefined",
    ts: "var let const function return if else for while switch case break continue new class extends this typeof instanceof interface type enum implements public private protected readonly import export default async await null true false undefined as",
    json: "true false null",
    java: "public private protected class interface extends implements static final void int long double float boolean char String new return if else for while switch case break continue try catch finally throw throws import package this super null true false",
    kotlin: "val var fun class object interface data enum when if else for while return import package private public internal protected override suspend companion init try catch finally throw null true false this super",
    python: "def class return if elif else for while in not and or import from as try except finally raise with lambda None True False yield pass global nonlocal async await self",
    bash: "if then else fi for do done while case esac function return export local echo cd rm cp mv mkdir sudo exit",
    go: "package import func var const type struct interface return if else for range switch case break continue go defer chan map nil true false",
    rust: "fn let mut const struct enum impl trait pub use mod return if else match for while loop break continue Some None Ok Err self true false",
    css: "",
    html: ""
  };

  var HASH_COMMENT = { python: 1, py: 1, bash: 1, sh: 1, shell: 1, yaml: 1, yml: 1, toml: 1, ruby: 1, dockerfile: 1 };

  function escapeHtml(s) {
    return s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
  }

  function span(cls, text) {
    return '<span class="tok-' + cls + '">' + escapeHtml(text) + "</span>";
  }

  function highlight(code, lang) {
    var l = (lang || "").toLowerCase();
    if (["text", "plain", "txt", "md", "markdown", "console", ""].indexOf(l) >= 0) return escapeHtml(code);
    var kwSet = {};
    (KEYWORDS[l] || KEYWORDS.js || "").split(" ").forEach(function (k) {
      if (k) kwSet[k] = 1;
    });
    var hash = HASH_COMMENT[l] === 1;
    var out = "";
    var i = 0;
    while (i < code.length) {
      var c = code[i];
      if (hash && c === "#") {
        var le = code.indexOf("\n", i);
        var stop = le < 0 ? code.length : le;
        out += span("com", code.slice(i, stop));
        i = stop;
        continue;
      }
      if (!hash && code.startsWith("//", i)) {
        var le2 = code.indexOf("\n", i);
        var stop2 = le2 < 0 ? code.length : le2;
        out += span("com", code.slice(i, stop2));
        i = stop2;
        continue;
      }
      if (!hash && code.startsWith("/*", i)) {
        var be = code.indexOf("*/", i + 2);
        var stop3 = be < 0 ? code.length : be + 2;
        out += span("com", code.slice(i, stop3));
        i = stop3;
        continue;
      }
      if (c === '"' || c === "'" || c === "`") {
        var q = c;
        var j = i + 1;
        while (j < code.length) {
          if (code[j] === "\\") {
            j += 2;
            continue;
          }
          if (code[j] === q) {
            j++;
            break;
          }
          if (code[j] === "\n" && q !== "`") break;
          j++;
        }
        out += span("str", code.slice(i, j));
        i = j;
        continue;
      }
      if (/[0-9]/.test(c) && !/[A-Za-z_$]/.test(code[i - 1] || "")) {
        var m = /^[0-9][0-9a-fA-FxX._]*/.exec(code.slice(i));
        out += span("num", m[0]);
        i += m[0].length;
        continue;
      }
      if (/[A-Za-z_$]/.test(c)) {
        var w = /^[A-Za-z_$][\w$]*/.exec(code.slice(i))[0];
        var after = code.slice(i + w.length).match(/^\s*\(/);
        if (kwSet[w]) out += span("kw", w);
        else if (after) out += span("fn", w);
        else out += escapeHtml(w);
        i += w.length;
        continue;
      }
      out += escapeHtml(c);
      i++;
    }
    return out;
  }

  function decorate(html) {
    var box = document.createElement("div");
    box.innerHTML = html;
    // 代码高亮
    box.querySelectorAll("pre > code").forEach(function (node) {
      var cls = node.className || "";
      var m = /language-([\w+-]+)/.exec(cls);
      node.innerHTML = highlight(node.textContent, m ? m[1] : "");
    });
    // 表格外面不需要额外包一层，CSS 已经处理横滚
    return box.innerHTML;
  }

  function stripFrontmatter(text) {
    // 预览只渲染正文；frontmatter 已经在「属性」里单独编辑
    if (text.slice(0, 4) !== "---\n") return text;
    var end = text.indexOf("\n---", 4);
    if (end < 0) return text;
    var after = text.indexOf("\n", end + 4);
    return after < 0 ? "" : text.slice(after + 1);
  }

  // 渲染完之后的公共收尾：剧透点击、离线图片替换、滚回顶部
  function finish(doc) {
    // 点一下揭开剧透
    doc.querySelectorAll(".spoiler").forEach(function (node) {
      node.addEventListener("click", function () {
        node.classList.toggle("revealed");
      });
    });
    // 离线预览的 base 是 assets，仓库里的图一个都加载不到：换成一句说明，别留裂图图标
    doc.querySelectorAll("img").forEach(function (img) {
      var replace = function () {
        if (!img.parentNode) return;
        var chip = document.createElement("span");
        chip.className = "offline-image";
        chip.textContent = "图片 " + (img.getAttribute("alt") || "（无 alt）") +
          " · " + (img.getAttribute("src") || "") + " · 离线预览不加载，站点上可见";
        img.parentNode.replaceChild(chip, img);
      };
      img.addEventListener("error", replace);
      if (img.complete && img.naturalWidth === 0) replace();
    });
    window.scrollTo(0, 0);
  }

  window.renderDoc = function (markdownText) {
    var doc = document.getElementById("doc");
    var body = stripFrontmatter(String(markdownText || ""));
    if (!body.trim()) {
      doc.innerHTML = '<p class="empty-hint">正文是空的</p>';
      return;
    }
    var html;
    try {
      html = md.render(body);
    } catch (e) {
      doc.innerHTML = '<p class="empty-hint">渲染失败：' + escapeHtml(String(e)) + "</p>";
      return;
    }
    doc.innerHTML = decorate(html);
    finish(doc);
  };

  /**
   * 直接渲染一段 HTML（T4.1③ 本地解密预览用）。
   * 这段 HTML 是构建脚本用同一个 markdown-it 渲染出来的，本来就是我们自己的产物；
   * 但它毕竟是磁盘上的文本，脚本与内联事件一律剥掉，只留结构。
   */
  window.renderHtml = function (htmlText) {
    var doc = document.getElementById("doc");
    var raw = String(htmlText || "");
    if (!raw.trim()) {
      doc.innerHTML = '<p class="empty-hint">解密结果是空的</p>';
      return;
    }
    var safe = raw
      .replace(/<script[\s\S]*?<\/script>/gi, "")
      .replace(/\son[a-z]+\s*=\s*"[^"]*"/gi, "")
      .replace(/\son[a-z]+\s*=\s*'[^']*'/gi, "")
      .replace(/\son[a-z]+\s*=\s*[^\s>]+/gi, "")
      .replace(/javascript:/gi, "");
    doc.innerHTML = safe;
    finish(doc);
  };

  window.renderError = function (message) {
    document.getElementById("doc").innerHTML =
      '<p class="empty-hint">' + escapeHtml(String(message)) + "</p>";
  };
})();