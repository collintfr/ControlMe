"""Generate ControlMe SVG mockups. Run: python3 gen.py <outdir>"""
import math
import sys
from html import escape

OUT = sys.argv[1]
W, H = 360, 800

# Design tokens
BG = "#0E1014"
SURF = "#171A20"
SURF2 = "#20242C"
LINE = "#2A2F38"
TXT = "#ECEEF1"
MUTED = "#9BA1AA"
DIM = "#5E646D"
ACC = "#8EA2FF"      # periwinkle accent
ACC_DK = "#2B3366"
WARN = "#F5B562"
BAD = "#F2857B"
OK = "#7FD3A0"
FONT = "Inter, Roboto, 'Segoe UI', system-ui, sans-serif"

APP_COLORS = {
    "YouTube": "#E25555", "Reddit": "#F2784B", "Instagram": "#C2589B",
    "Chrome": "#4F8FDB", "Messages": "#4FB878", "X": "#55595F",
    "TikTok": "#3A3D42", "Maps": "#3FA27A", "Spotify": "#2FB35A",
    "Phone": "#4FB878", "Camera": "#7D838C", "Contacts": "#4F8FDB",
    "Clock": "#6C7BD9", "Signal": "#3A76F0", "Kindle": "#C98A3B",
}


def t(x, y, s, size=14, weight=400, fill=TXT, anchor="start", extra=""):
    return (f'<text x="{x}" y="{y}" font-size="{size}" font-weight="{weight}" '
            f'fill="{fill}" text-anchor="{anchor}" {extra}>{escape(s)}</text>')


def r(x, y, w, h, rad=0, fill=SURF, stroke=None, sw=1, extra=""):
    s = f' stroke="{stroke}" stroke-width="{sw}"' if stroke else ""
    return f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{rad}" fill="{fill}"{s} {extra}/>'


def card(x, y, w, h, fill=SURF, rad=20):
    return r(x, y, w, h, rad, fill)


def avatar(x, y, name, size=36):
    c = APP_COLORS.get(name, "#666")
    return (r(x, y, size, size, size * 0.3, c) +
            t(x + size / 2, y + size / 2 + size * 0.17, name[0], size * 0.45, 700, "#fff", "middle"))


def bar(x, y, w, frac, color, h=6):
    return r(x, y, w, h, h / 2, SURF2) + r(x, y, max(h, w * min(frac, 1)), h, h / 2, color)


def toggle(x, y, on=True):
    if on:
        return r(x, y, 44, 26, 13, ACC) + f'<circle cx="{x+31}" cy="{y+13}" r="9" fill="{ACC_DK}"/>'
    return r(x, y, 44, 26, 13, SURF2, LINE, 2) + f'<circle cx="{x+13}" cy="{y+13}" r="7" fill="{DIM}"/>'


def chip(x, y, label, active=False, h=32):
    w = len(label) * 7.2 + 28
    fill = ACC_DK if active else "none"
    stroke = ACC_DK if active else LINE
    col = TXT if active else MUTED
    return r(x, y, w, h, h / 2, fill, stroke, 1.5) + t(x + w / 2, y + h / 2 + 5, label, 13, 500, col, "middle"), w


def button(x, y, w, label, kind="filled", h=52):
    if kind == "filled":
        return r(x, y, w, h, h / 2, ACC) + t(x + w / 2, y + h / 2 + 6, label, 16, 600, "#10142B", "middle")
    if kind == "disabled":
        return r(x, y, w, h, h / 2, SURF2) + t(x + w / 2, y + h / 2 + 6, label, 16, 600, DIM, "middle")
    if kind == "tonal":
        return r(x, y, w, h, h / 2, ACC_DK) + t(x + w / 2, y + h / 2 + 6, label, 16, 600, TXT, "middle")
    return r(x, y, w, h, h / 2, "none", LINE, 1.5) + t(x + w / 2, y + h / 2 + 6, label, 16, 600, TXT, "middle")


def ring(cx, cy, rad, frac, color, sw=14, track=SURF2):
    circ = 2 * math.pi * rad
    return (f'<circle cx="{cx}" cy="{cy}" r="{rad}" fill="none" stroke="{track}" stroke-width="{sw}"/>'
            f'<circle cx="{cx}" cy="{cy}" r="{rad}" fill="none" stroke="{color}" stroke-width="{sw}" '
            f'stroke-linecap="round" stroke-dasharray="{circ*frac:.1f} {circ:.1f}" '
            f'transform="rotate(-90 {cx} {cy})"/>')


def status_bar(fill=TXT):
    return (t(24, 22, "9:41", 13, 600, fill) +
            r(310, 11, 22, 11, 3, "none", fill, 1.5) + r(312, 13, 14, 7, 1.5, fill) +
            f'<path d="M286 22 L300 22 L300 10 Z" fill="{fill}"/>')


def back(title, sub=None):
    s = f'<path d="M30 62 L20 72 L30 82 M20 72 L42 72" stroke="{TXT}" stroke-width="2.4" fill="none" stroke-linecap="round" stroke-linejoin="round"/>'
    s += t(58, 79, title, 20, 600)
    if sub:
        s += t(58, 99, sub, 13, 400, MUTED)
    return s


def globe(cx, cy, rad, col):
    return (f'<circle cx="{cx}" cy="{cy}" r="{rad}" fill="none" stroke="{col}" stroke-width="2"/>'
            f'<ellipse cx="{cx}" cy="{cy}" rx="{rad*0.47:.1f}" ry="{rad}" fill="none" stroke="{col}" stroke-width="2"/>'
            f'<line x1="{cx-rad}" y1="{cy}" x2="{cx+rad}" y2="{cy}" stroke="{col}" stroke-width="2"/>')


def nav(active):
    items = ["Today", "Apps", "Websites", "Plan", "Settings"]
    s = r(0, 724, W, 76, 0, SURF) + f'<line x1="0" y1="724" x2="{W}" y2="724" stroke="{LINE}"/>'
    for i, name in enumerate(items):
        cx = 36 + i * 72
        on = name == active
        col = TXT if on else MUTED
        if on:
            s += r(cx - 30, 736, 60, 30, 15, ACC_DK)
        cy = 751
        if name == "Today":
            s += f'<circle cx="{cx}" cy="{cy}" r="8" fill="none" stroke="{col}" stroke-width="2"/>'
            s += f'<path d="M{cx} {cy-8} A8 8 0 0 1 {cx+8} {cy}" fill="none" stroke="{col}" stroke-width="4"/>'
        elif name == "Apps":
            for dx in (-5, 5):
                for dy in (-5, 5):
                    s += r(cx + dx - 3.5, cy + dy - 3.5, 7, 7, 2, col)
        elif name == "Websites":
            s += globe(cx, cy, 8, col)
        elif name == "Plan":
            for k, hh in enumerate((14, 10, 6)):
                s += r(cx - 8 + k * 6, cy + 7 - hh, 4, hh, 1, col)
        else:
            s += f'<circle cx="{cx}" cy="{cy}" r="7" fill="none" stroke="{col}" stroke-width="2"/>'
            for a in range(0, 360, 60):
                ax, ay = cx + 9 * math.cos(math.radians(a)), cy + 9 * math.sin(math.radians(a))
                s += f'<circle cx="{ax:.1f}" cy="{ay:.1f}" r="1.8" fill="{col}"/>'
        s += t(cx, 785, name, 12, 600 if on else 500, col, "middle")
    return s


def info(x, y, w, lines, color=ACC):
    h = 24 + 18 * len(lines)
    s = r(x, y, w, h, 16, SURF, None) + r(x, y, 4, h, 2, color)
    s += f'<circle cx="{x+24}" cy="{y+21}" r="8" fill="none" stroke="{color}" stroke-width="1.8"/>'
    s += t(x + 24, y + 25, "i", 11, 700, color, "middle")
    for i, ln in enumerate(lines):
        s += t(x + 42, y + 25 + 18 * i, ln, 13, 400, MUTED)
    return s


def svg(name, body, h=H, bg=BG):
    doc = (f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{h}" viewBox="0 0 {W} {h}" '
           f'font-family="{FONT}">\n<rect width="{W}" height="{h}" rx="28" fill="{bg}"/>\n{body}\n</svg>\n')
    with open(f"{OUT}/{name}", "w") as f:
        f.write(doc)


# ---------- 01 Today ----------
def today():
    s = status_bar()
    s += t(24, 76, "Today", 28, 700) + t(24, 100, "Monday, December 21", 14, 400, MUTED)
    s += ring(180, 214, 82, 0.68, ACC)
    s += t(180, 212, "1h 42m", 30, 700, TXT, "middle")
    s += t(180, 236, "of 2h 30m", 14, 400, MUTED, "middle")
    s += t(180, 256, "48m left", 14, 600, ACC, "middle")
    s += t(180, 330, "Your limit drops to 2h 15m on Monday, Dec 28.", 13, 400, MUTED, "middle")
    # lockdown card
    s += card(16, 350, 328, 66)
    s += f'<circle cx="46" cy="383" r="16" fill="{ACC_DK}"/><path d="M50 374 A10 10 0 1 0 52 390 A8 8 0 0 1 50 374 Z" fill="{ACC}"/>'
    s += t(74, 378, "Sleep lockdown starts at 10:00 PM", 15, 600)
    s += t(74, 398, "Only essential apps open until 6:00 AM.", 13, 400, MUTED)
    # top apps
    s += t(24, 446, "Top apps today", 16, 600)
    rows = [("YouTube", "52m of 1h", 0.87, WARN), ("Reddit", "21m · Opened 4 of 6 times", 0.66, ACC),
            ("Instagram", "9m of 20m", 0.45, ACC), ("Chrome", "14m · No limit", 0, DIM),
            ("Messages", "38m · Not counted", 0, DIM)]
    y = 462
    for name, sub, frac, col in rows:
        s += avatar(24, y, name, 34)
        s += t(70, y + 15, name, 14, 600) + t(70, y + 32, sub, 12, 400, MUTED)
        if frac:
            s += bar(236, y + 14, 100, frac, col)
        y += 44
    # overrides
    s += card(16, 684 - 10, 328, 40, SURF, 14)
    s += t(32, 699, "Overrides this week", 13, 500, MUTED)
    for i in range(3):
        s += f'<circle cx="{288+i*16}" cy="694" r="5" fill="{WARN if i == 0 else SURF2}" stroke="{LINE}"/>'
    s += t(160, 699, "1 of 3 used", 13, 600, TXT)
    s += nav("Today")
    svg("01-today.svg", s)


# ---------- 02 Apps ----------
def apps():
    s = status_bar()
    s += t(24, 76, "Apps", 28, 700)
    s += r(16, 96, 328, 46, 23, SURF2)
    s += f'<circle cx="42" cy="117" r="7" fill="none" stroke="{MUTED}" stroke-width="2"/><line x1="47" y1="122" x2="52" y2="127" stroke="{MUTED}" stroke-width="2"/>'
    s += t(62, 124, "Search apps", 15, 400, MUTED)
    x = 16
    for lab, act in [("All", True), ("Controlled 6", False), ("Banned 2", False), ("Not counted 5", False)]:
        c, w = chip(x, 156, lab, act)
        s += c
        x += w + 8
    sections = [
        ("Controlled", [("YouTube", "1h a day · Wait 30s before opening"),
                        ("Reddit", "Wait 60s · Up to 6 opens a day"),
                        ("Instagram", "20m a day · Only 7–9 PM"),
                        ("X", "Earn every open with an override")]),
        ("Banned", [("TikTok", "Blocks on open · Asks you to uninstall")]),
        ("Not counted", [("Messages", "Doesn't count toward your total"),
                         ("Maps", "Doesn't count toward your total")]),
    ]
    y = 214
    for head, items in sections:
        s += t(24, y, head.upper(), 12, 700, MUTED, extra='letter-spacing="1.2"')
        y += 12
        s += card(16, y, 328, 58 * len(items), SURF, 18)
        for i, (name, sub) in enumerate(items):
            yy = y + i * 58
            if i:
                s += f'<line x1="70" y1="{yy}" x2="344" y2="{yy}" stroke="{LINE}"/>'
            s += avatar(28, yy + 11, name, 36)
            col = BAD if head == "Banned" else MUTED
            s += t(76, yy + 26, name, 15, 600) + t(76, yy + 44, sub, 12, 400, col)
            s += f'<path d="M322 {yy+23} L328 {yy+29} L322 {yy+35}" stroke="{DIM}" stroke-width="2" fill="none"/>'
        y += 58 * len(items) + 30
    # FAB
    s += r(268, 650, 60, 56, 18, ACC) + t(298, 688, "+", 30, 500, "#10142B", "middle")
    s += nav("Apps")
    svg("02-apps.svg", s)


# ---------- 03 App rules ----------
def app_rules():
    s = status_bar()
    s += back("YouTube", "Controlled app")
    # segmented
    segs = ["Banned", "Controlled", "Not counted", "Essential"]
    s += r(16, 116, 328, 40, 20, "none", LINE, 1.5)
    for i, lab in enumerate(segs):
        x = 16 + i * 82
        if lab == "Controlled":
            s += r(x + 2, 118, 78, 36, 18, ACC_DK)
        s += t(x + 41, 141, lab, 12, 600 if lab == "Controlled" else 500, TXT if lab == "Controlled" else MUTED, "middle")
    s += t(24, 186, "RULES · TURN ON ANY YOU WANT", 12, 700, MUTED, extra='letter-spacing="1.2"')
    rules = [("Daily time limit", "1h a day", True),
             ("Wait before opening", "30 seconds each time", True),
             ("Allowed times", "7:00 PM to 9:00 PM", False),
             ("Opens per day", "Up to 6 times", False),
             ("Earn every open", "Needs an override each time", False),
             ("Break reminder", "Every 20 minutes", True),
             ("Counts toward daily total", "Adds to your 2h 30m", True)]
    y = 198
    s += card(16, y, 328, 58 * len(rules), SURF, 18)
    for i, (name, sub, on) in enumerate(rules):
        yy = y + i * 58
        if i:
            s += f'<line x1="32" y1="{yy}" x2="328" y2="{yy}" stroke="{LINE}"/>'
        s += t(32, yy + 26, name, 15, 600, TXT if on else MUTED)
        s += t(32, yy + 44, sub, 12, 400, ACC if on else DIM)
        s += toggle(284, yy + 16, on)
    y += 58 * len(rules) + 16
    # pending change
    s += r(16, y, 328, 108, 18, "#2A2416")
    s += t(32, y + 26, "Waiting to start", 13, 700, WARN)
    s += t(32, y + 46, "Daily limit 1h → 1h 30m starts", 13, 400, TXT)
    s += t(32, y + 64, "Tuesday at 9:14 AM.", 13, 400, TXT)
    s += r(268, y + 22, 64, 32, 16, "none", WARN, 1.5) + t(300, y + 43, "Cancel", 13, 600, WARN, "middle")
    s += t(32, y + 96, "Start now with an override", 13, 600, ACC)
    y += 116
    s += info(16, y, 328, ["Looser rules start in 24 hours.", "Stricter rules start right away."])
    svg("03-app-rules.svg", s)


# ---------- 04 Breather ----------
def breather():
    s = '<defs><radialGradient id="g" cx="50%" cy="45%" r="60%"><stop offset="0" stop-color="#1D2350"/><stop offset="1" stop-color="#0B0D12"/></radialGradient></defs>'
    s += r(0, 0, W, H, 28, "url(#g)")
    s += status_bar()
    s += avatar(152, 84, "Reddit", 24) + t(184, 101, "Reddit", 14, 600, MUTED)
    s += t(180, 176, "Take a breath.", 30, 700, TXT, "middle")
    s += t(180, 206, "Breathe in as the circle grows.", 15, 400, MUTED, "middle")
    for rad, op in ((130, 0.08), (108, 0.14), (86, 0.25)):
        s += f'<circle cx="180" cy="380" r="{rad}" fill="{ACC}" opacity="{op}"/>'
    s += ring(180, 380, 86, 0.62, ACC, 4, "none")
    s += t(180, 398, "23", 52, 700, TXT, "middle")
    s += t(180, 540, "You've opened Reddit 4 times today.", 15, 500, TXT, "middle")
    s += t(180, 564, "Do you still want to open it?", 15, 400, MUTED, "middle")
    s += button(24, 640, 312, "Close Reddit", "filled")
    s += button(24, 704, 312, "Open Reddit in 23 seconds", "disabled")
    svg("04-breather.svg", s)


# ---------- 05 Time's up ----------
def times_up():
    s = status_bar()
    s += f'<circle cx="180" cy="116" r="36" fill="#2A2416"/>'
    s += f'<path d="M168 98 H192 M168 134 H192 M170 98 Q170 114 180 116 Q190 114 190 98 M170 134 Q170 118 180 116 Q190 118 190 134" stroke="{WARN}" stroke-width="2.5" fill="none" stroke-linecap="round"/>'
    s += t(180, 190, "You've used your 2h 30m", 22, 700, TXT, "middle")
    s += t(180, 218, "for today.", 22, 700, TXT, "middle")
    s += t(180, 252, "Apps that count toward your total are", 14, 400, MUTED, "middle")
    s += t(180, 272, "paused until 12:00 AM. Essential apps still open.", 14, 400, MUTED, "middle")
    s += button(24, 300, 312, "Close YouTube", "filled")
    s += f'<line x1="24" y1="384" x2="336" y2="384" stroke="{LINE}"/>'
    s += t(24, 420, "Need more time?", 17, 700)
    s += t(24, 444, "Earn an override. You have 2 left this week.", 13, 400, MUTED)
    s += t(24, 462, "Every override takes the same effort.", 13, 400, MUTED)
    opts = [("Write your reason", "150 words, no pasting", "✎"),
            ("Move the slider", "Hit the number 5 times", "↔"),
            ("Tap numbers in order", "1 to 25, 3 rounds", "#")]
    y = 482
    for name, sub, ic in opts:
        s += card(16, y, 328, 64, SURF, 18)
        s += r(30, y + 14, 36, 36, 12, ACC_DK) + t(48, y + 38, ic, 17, 700, ACC, "middle")
        s += t(80, y + 29, name, 15, 600) + t(80, y + 48, sub, 12, 400, MUTED)
        s += f'<path d="M318 {y+26} L324 {y+32} L318 {y+38}" stroke="{DIM}" stroke-width="2" fill="none"/>'
        y += 74
    s += t(180, 726, "When you finish, you choose how much time you need.", 13, 400, DIM, "middle")
    svg("05-times-up.svg", s)


# ---------- 06 Reason ----------
def reason():
    s = status_bar()
    s += back("Write your reason")
    s += t(24, 128, "Why do you need YouTube right now?", 17, 600)
    s += r(16, 144, 328, 300, 18, SURF, ACC, 1.5)
    lines = ["I need to watch the tutorial my", "manager sent for tomorrow's", "training. It is 40 minutes long and",
             "I have to take notes on the steps", "for setting up the new billing", "system. I can't find the same", "video anywhere else, and the",
             "written guide skips the part about", "importing old invoices. I'll close", "the app as soon as it ends|"]
    for i, ln in enumerate(lines):
        s += t(32, 174 + i * 24, ln, 15, 400)
    s += t(24, 474, "87 of 150 words", 14, 600, ACC)
    s += bar(150, 465, 194, 87 / 150, ACC)
    s += t(24, 498, "You can't paste here. Words that repeat don't count.", 12, 400, MUTED)
    s += t(24, 540, "Unlock for", 15, 600)
    x = 24
    for lab, act in [("15 min", True), ("30 min", False), ("1 hour", False), ("Other", False)]:
        c, w = chip(x, 554, lab, act, 36)
        s += c
        x += w + 10
    s += t(24, 620, "Pick the time you need. You can pick any amount.", 12, 400, DIM)
    s += button(24, 700, 312, "Unlock YouTube", "disabled")
    svg("06-override-reason.svg", s)


# ---------- 07 Slider ----------
def slider():
    s = status_bar()
    s += back("Move the slider", "Override for YouTube")
    s += t(180, 160, "Round 2 of 5", 14, 600, MUTED, "middle")
    for i in range(5):
        col = OK if i < 1 else (ACC if i == 1 else SURF2)
        s += f'<circle cx="{148+i*16}" cy="182" r="5" fill="{col}"/>'
    s += t(180, 236, "Stop the slider on", 18, 500, TXT, "middle")
    s += t(180, 330, "64", 96, 800, ACC, "middle")
    # slider
    x0, x1, y = 36, 324, 440
    v = 58
    tx = x0 + (x1 - x0) * v / 100
    s += r(x0, y - 4, x1 - x0, 8, 4, SURF2) + r(x0, y - 4, tx - x0, 8, 4, ACC)
    s += f'<circle cx="{tx}" cy="{y}" r="14" fill="{ACC}"/>'
    s += r(tx - 22, y - 58, 44, 32, 10, SURF2) + t(tx, y - 36, str(v), 15, 700, TXT, "middle")
    s += t(x0, y + 36, "1", 12, 400, DIM) + t(x1, y + 36, "100", 12, 400, DIM, "end")
    s += info(16, 520, 328, ["Let go when the slider shows 64.", "If you miss, you get a new number."])
    s += button(24, 700, 312, "Cancel", "outline")
    svg("07-override-slider.svg", s)


# ---------- 08 Tap order ----------
def tap_order():
    import random
    rnd = random.Random(7)
    nums = list(range(1, 26))
    rnd.shuffle(nums)
    s = status_bar()
    s += back("Tap numbers in order", "Override for YouTube")
    s += t(24, 150, "Round 1 of 3", 14, 600, MUTED)
    s += t(336, 150, "Next: 8", 18, 700, ACC, "end")
    size, gap, x0, y0 = 58, 8, 17, 176
    for i, n in enumerate(nums):
        x = x0 + (i % 5) * (size + gap)
        y = y0 + (i // 5) * (size + gap)
        done = n < 8
        if done:
            s += r(x, y, size, size, 16, "#16261E")
            s += f'<path d="M{x+20} {y+30} L{x+27} {y+37} L{x+39} {y+23}" stroke="{OK}" stroke-width="3" fill="none" stroke-linecap="round"/>'
        else:
            s += r(x, y, size, size, 16, SURF2)
            s += t(x + size / 2, y + size / 2 + 7, str(n), 20, 700, TXT, "middle")
    s += info(16, 520, 328, ["A wrong tap starts this round over.", "The numbers move each round."])
    s += button(24, 700, 312, "Cancel", "outline")
    svg("08-override-tap-order.svg", s)


# ---------- 09 Lockdown ----------
def lockdown():
    s = '<defs><linearGradient id="n" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#141A3A"/><stop offset="1" stop-color="#090B10"/></linearGradient></defs>'
    s += r(0, 0, W, H, 28, "url(#n)")
    s += status_bar()
    for (sx, sy, sr) in [(60, 70, 1.2), (300, 90, 1.5), (250, 50, 1), (90, 150, 1), (320, 170, 1.2), (40, 210, 1)]:
        s += f'<circle cx="{sx}" cy="{sy}" r="{sr}" fill="#fff" opacity=".6"/>'
    s += f'<path d="M196 92 A34 34 0 1 0 204 150 A28 28 0 0 1 196 92 Z" fill="{ACC}"/>'
    s += t(180, 208, "Sleep lockdown is on", 24, 700, TXT, "middle")
    s += t(180, 236, "Ends at 6:00 AM · 7h 12m left", 15, 400, MUTED, "middle")
    s += t(24, 290, "These apps still open", 15, 600)
    ess = ["Phone", "Messages", "Contacts", "Camera", "Clock", "Maps"]
    for i, n in enumerate(ess):
        cx = 24 + (i % 3) * 108
        cy = 306 + (i // 3) * 104
        s += r(cx, cy, 96, 92, 20, SURF)
        s += avatar(cx + 28, cy + 14, n, 40)
        s += t(cx + 48, cy + 76, n, 13, 500, TXT, "middle")
    s += card(16, 532, 328, 56, SURF, 16)
    s += t(32, 565, "Emergency calls always work.", 14, 500, OK)
    s += t(180, 640, "Wind down: your screen turns gray at night.", 13, 400, DIM, "middle")
    s += button(24, 690, 312, "End lockdown early", "outline")
    s += t(180, 770, "Ending early takes an override.", 12, 400, DIM, "middle")
    svg("09-lockdown.svg", s)


# ---------- 10 Lockdown schedule ----------
def lockdown_schedule():
    s = status_bar()
    s += back("Sleep lockdown")
    s += card(16, 104, 328, 60, SURF, 18)
    s += t(32, 140, "Turn on sleep lockdown", 15, 600) + toggle(284, 121, True)
    s += t(24, 196, "DAYS", 12, 700, MUTED, extra='letter-spacing="1.2"')
    days = ["S", "M", "T", "W", "T", "F", "S"]
    on = [True, True, True, True, True, False, False]
    for i, d in enumerate(days):
        cx = 38 + i * 47
        s += f'<circle cx="{cx}" cy="226" r="19" fill="{ACC_DK if on[i] else "none"}" stroke="{ACC_DK if on[i] else LINE}" stroke-width="1.5"/>'
        s += t(cx, 231, d, 14, 600, TXT if on[i] else MUTED, "middle")
    s += t(24, 278, "TIMES", 12, 700, MUTED, extra='letter-spacing="1.2"')
    for i, (lab, val) in enumerate([("Starts", "10:00 PM"), ("Ends", "6:00 AM")]):
        x = 16 + i * 168
        s += card(x, 290, 160, 76, SURF, 18)
        s += t(x + 16, 318, lab, 13, 500, MUTED) + t(x + 16, 348, val, 22, 700)
    s += card(16, 378, 328, 60, SURF, 18)
    s += t(32, 404, "Remind me 30 minutes before", 15, 600) + t(32, 422, "A notice tells you lockdown is close.", 12, 400, MUTED)
    s += toggle(284, 395, True)
    s += t(24, 470, "APPS THAT STILL OPEN", 12, 700, MUTED, extra='letter-spacing="1.2"')
    ess = ["Phone", "Messages", "Contacts", "Camera", "Clock", "Signal"]
    s += card(16, 482, 328, 40 * 3 + 8, SURF, 18)
    for i, n in enumerate(ess):
        x = 28 + (i % 2) * 160
        y = 494 + (i // 2) * 40
        s += avatar(x, y, n, 28) + t(x + 38, y + 19, n, 14, 500)
    s += t(24, 640, "+ Add an app", 15, 600, ACC)
    s += info(16, 664, 328, ["Shorter lockdowns start in 24 hours.", "Longer ones start right away."])
    svg("10-lockdown-schedule.svg", s)


# ---------- 11 Plan ----------
def plan():
    s = status_bar()
    s += t(24, 76, "Plan", 28, 700)
    s += r(16, 92, 328, 40, 20, "none", LINE, 1.5) + r(18, 94, 162, 36, 18, ACC_DK)
    s += t(99, 117, "Daily total", 13, 600, TXT, "middle") + t(261, 117, "Each app", 13, 500, MUTED, "middle")
    # chart
    s += card(16, 146, 328, 220, SURF, 20)
    vals = [185, 167, 150, 135, 122, 110, 99, 90]  # minutes
    labels = ["3h05", "2h47", "2h30", "2h15", "2h02", "1h50", "1h39", "1h30"]
    base, top, maxv = 330, 176, 200
    for gv, gl in [(60, "1h"), (120, "2h"), (180, "3h")]:
        gy = base - (base - top) * gv / maxv
        s += f'<line x1="56" y1="{gy}" x2="330" y2="{gy}" stroke="{LINE}" stroke-dasharray="3 4"/>'
        s += t(46, gy + 4, gl, 11, 400, DIM, "end")
    for i, v in enumerate(vals):
        x = 64 + i * 33
        h = (base - top) * v / maxv
        if i < 2:
            s += r(x, base - h, 22, h, 6, "#3B4579")
        elif i == 2:
            s += r(x, base - h, 22, h, 6, ACC)
            s += t(x + 11, base - h - 8, labels[i], 11, 700, ACC, "middle")
        else:
            s += r(x, base - h, 22, h, 6, "none", ACC, 1.5, 'stroke-dasharray="4 3" opacity=".7"')
        s += t(x + 11, 350, f"W{i+1}", 11, 500, TXT if i == 2 else DIM, "middle")
    s += f'<line x1="56" y1="{base - (base-top)*90/maxv}" x2="330" y2="{base - (base-top)*90/maxv}" stroke="{OK}" stroke-width="1.5"/>'
    s += t(32, 168, "Daily limit by week", 12, 600, MUTED)
    s += f'<line x1="232" y1="164" x2="248" y2="164" stroke="{OK}" stroke-width="2"/>' + t(254, 168, "Stop at 1h 30m", 11, 600, OK)
    # settings
    s += t(24, 396, "Next step: Monday, Dec 28 → 2h 15m a day", 14, 600, ACC)
    rows = [("Start at", "3h 05m a day"), ("Step down by", "10% each week"), ("Stop at", "1h 30m a day"),
            ("Step-down day", "Monday")]
    y = 412
    s += card(16, y, 328, 48 * 4, SURF, 18)
    for i, (a, b) in enumerate(rows):
        yy = y + i * 48
        if i:
            s += f'<line x1="32" y1="{yy}" x2="328" y2="{yy}" stroke="{LINE}"/>'
        s += t(32, yy + 30, a, 14, 500, MUTED) + t(310, yy + 30, b, 14, 600, TXT, "end")
        s += f'<path d="M318 {yy+19} L324 {yy+25} L318 {yy+31}" stroke="{DIM}" stroke-width="2" fill="none"/>'
    y += 48 * 4 + 12
    s += card(16, y, 328, 76, SURF, 18)
    s += t(32, y + 28, "Pause if I go over", 15, 600)
    s += t(32, y + 48, "Skip next week's step if I go over", 12, 400, MUTED)
    s += t(32, y + 64, "my limit on 3 or more days.", 12, 400, MUTED)
    s += toggle(284, y + 25, True)
    s += nav("Plan")
    svg("11-plan.svg", s)


# ---------- 12 Settings ----------
def settings():
    s = status_bar()
    s += t(24, 76, "Settings", 28, 700)

    def section(y, head, rows):
        out = t(24, y, head.upper(), 12, 700, MUTED, extra='letter-spacing="1.2"')
        y += 10
        out += card(16, y, 328, 44 * len(rows), SURF, 18)
        for i, (a, b, col) in enumerate(rows):
            yy = y + i * 44
            if i:
                out += f'<line x1="32" y1="{yy}" x2="328" y2="{yy}" stroke="{LINE}"/>'
            out += t(32, yy + 28, a, 14, 500) + t(328, yy + 28, b, 13, 600, col, "end")
        return out, y + 44 * len(rows) + 28

    y = 112
    out, y = section(y, "Protection", [("Usage access", "On ✓", OK), ("Accessibility", "On ✓", OK),
                                       ("Device admin", "On ✓", OK), ("Guard ControlMe in Settings", "On ✓", OK)])
    s += out
    out, y = section(y, "Rules", [("Wait before looser rules start", "24 hours", ACC),
                                  ("Essential apps", "6 apps", ACC)])
    s += out
    out, y = section(y, "Overrides", [("Overrides each week", "3", ACC), ("Slider and tap rounds", "5 and 3", ACC),
                                      ("Ways to earn one", "Reason, slider, tap", ACC)])
    s += out
    s += t(24, y, "UPDATES", 12, 700, MUTED, extra='letter-spacing="1.2"')
    s += card(16, y + 10, 328, 58, SURF, 18)
    s += t(32, y + 36, "Version 0.4.0 is ready", 14, 600) + t(32, y + 54, "You have 0.3.1", 12, 400, MUTED)
    s += r(254, y + 23, 76, 32, 16, ACC) + t(292, y + 44, "Update", 13, 700, "#10142B", "middle")
    s += nav("Settings")
    svg("12-settings.svg", s)


# ---------- 13 Settings guard ----------
def guard():
    s = status_bar()
    # faded android settings behind
    s += r(0, 40, W, 200, 0, "#1A1C20", extra='opacity=".5"')
    s += t(24, 80, "App info", 20, 600, DIM) + t(24, 120, "ControlMe", 16, 500, DIM)
    s += t(24, 160, "Force stop      Uninstall", 14, 500, DIM)
    s += r(0, 0, W, H, 28, "#0B0D12", extra='opacity=".85"')
    s += r(0, 230, W, 570, 28, SURF)
    s += r(160, 244, 40, 5, 2.5, DIM)
    s += f'<path d="M180 282 L212 294 V320 Q212 344 180 356 Q148 344 148 320 V294 Z" fill="{ACC_DK}" stroke="{ACC}" stroke-width="2"/>'
    s += f'<path d="M166 318 L176 328 L195 308" stroke="{ACC}" stroke-width="3" fill="none" stroke-linecap="round"/>'
    s += t(180, 400, "ControlMe guards this page", 22, 700, TXT, "middle")
    for i, ln in enumerate(["Changes here could turn off your limits.",
                            "To keep going, earn an override.",
                            "Any change you make starts in 24 hours."]):
        s += t(180, 432 + i * 22, ln, 14, 400, MUTED, "middle")
    s += button(24, 540, 312, "Go back", "filled")
    s += button(24, 604, 312, "Earn an override", "outline")
    s += t(180, 690, "You have 2 overrides left this week.", 13, 400, DIM, "middle")
    svg("13-settings-guard.svg", s)


# ---------- 14 Widgets ----------
def widgets():
    h = 560
    s = '<defs><linearGradient id="wp" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#2B3366"/><stop offset="1" stop-color="#3A1F3D"/></linearGradient></defs>'
    s += r(0, 0, W, h, 28, "url(#wp)")
    s += t(24, 40, "Widgets", 20, 700)
    # small
    s += r(24, 64, 148, 148, 28, "#14171DEE")
    s += ring(98, 128, 40, 0.68, ACC, 9)
    s += t(98, 128, "48m", 20, 700, TXT, "middle") + t(98, 146, "left", 12, 400, MUTED, "middle")
    s += t(98, 200, "1h 42m of 2h 30m", 11, 500, MUTED, "middle")
    s += t(98, 232, "Small (2×2)", 12, 600, TXT, "middle")
    # small lockdown
    s += r(188, 64, 148, 148, 28, "#14171DEE")
    s += f'<path d="M266 96 A22 22 0 1 0 270 134 A18 18 0 0 1 266 96 Z" fill="{ACC}"/>'
    s += t(262, 170, "Lockdown", 15, 700, TXT, "middle") + t(262, 190, "Ends 6:00 AM", 12, 400, MUTED, "middle")
    s += t(262, 232, "Small, during lockdown", 12, 600, TXT, "middle")
    # medium
    y = 260
    s += r(24, y, 312, 150, 28, "#14171DEE")
    s += ring(84, y + 75, 40, 0.68, ACC, 9)
    s += t(84, y + 76, "48m", 18, 700, TXT, "middle") + t(84, y + 93, "left", 11, 400, MUTED, "middle")
    rows = [("YouTube", "52m", 0.87, WARN), ("Reddit", "21m", 0.66, ACC), ("Instagram", "9m", 0.45, ACC)]
    for i, (n, v, f, c) in enumerate(rows):
        yy = y + 30 + i * 30
        s += avatar(144, yy - 2, n, 20)
        s += t(172, yy + 13, n, 13, 500) + t(320, yy + 13, v, 12, 600, MUTED, "end")
        s += bar(172, yy + 19, 148, f, c, 4)
    s += r(144, y + 118, 176, 0, 0)
    s += t(144, y + 136, "Lockdown at 10:00 PM", 11, 500, DIM)
    s += t(180, y + 176, "Medium (4×2)", 12, 600, TXT, "middle")
    s += t(180, y + 214, "Tap a widget to open Today.", 13, 400, MUTED, "middle")
    s += t(180, y + 236, "Widgets update every minute.", 13, 400, MUTED, "middle")
    svg("14-widgets.svg", s, h)


# ---------- 15 Over your limit ----------
def over_limit():
    h = 470
    s = t(24, 44, "Over your limit", 20, 700)
    s += ring(180, 170, 82, 1, BAD)
    s += t(180, 168, "2h 16m", 30, 700, TXT, "middle") + t(180, 192, "of 1h 4m", 14, 400, MUTED, "middle")
    s += t(180, 212, "1h 12m over", 14, 600, BAD, "middle")
    s += r(24, 290, 148, 148, 28, SURF) + ring(98, 364, 52, 1, BAD, 9)
    s += t(98, 366, "1h 12m", 18, 700, BAD, "middle") + t(98, 384, "over", 12, 400, BAD, "middle")
    s += r(188, 290, 148, 148, 28, SURF) + ring(222, 324, 18, 1, BAD, 5)
    s += t(252, 324, "1h 12m", 16, 700, BAD) + t(252, 340, "over", 11, 400, BAD)
    for i, (n, v) in enumerate([("YouTube", "52m"), ("Messages", "38m"), ("Reddit", "21m")]):
        s += t(204, 370 + i * 24, n, 12, 500) + t(320, 370 + i * 24, v, 12, 600, MUTED, "end")
    svg("15-over-limit.svg", s, h)


# ---------- 16 Emergency ----------
def emergency():
    s = status_bar()
    s += t(24, 130, "Turn off every limit", 24, 700) + t(24, 160, "for 24 hours?", 24, 700)
    points = ["Limits, blocks, waits, lockdown, and", "reminders all stop.", "ControlMe records your time, but it",
              "doesn't count.", "You can use this once. To get it back,", "you must spend an app override."]
    s += card(16, 190, 328, 172, SURF, 18)
    for i, ln in enumerate(points):
        if i % 2 == 0:
            s += t(32, 220 + i * 26, "•", 14, 700, BAD)
        s += t(48, 220 + i * 26, ln, 14)
    s += button(24, 394, 312, "Start emergency") + button(24, 458, 312, "Cancel", "outline")
    s += t(24, 560, "TODAY, AFTER YOU USE IT", 12, 700, MUTED, extra='letter-spacing="1.2"')
    s += r(16, 574, 328, 140, 18, "#2A2416")
    s += t(32, 602, "You've used your emergency", 15, 700, WARN)
    s += t(32, 626, "Spend 1 app override to get it back,", 13, 400, MUTED)
    s += t(32, 644, "so it's ready when you need it.", 13, 400, MUTED)
    s += button(32, 660, 150, "Get it back", h=40)
    svg("16-emergency.svg", s)


# ---------- 17 Websites ----------
def websites():
    s = status_bar()
    s += t(24, 76, "Websites", 28, 700)
    s += button(16, 96, 328, "+ Add a website", h=48)
    sections = [
        ("Your websites", [("reddit.com", "In Social · 1h a day · 8m today", MUTED), ("news.example.org", "20m a day · 4m today", MUTED)]),
        ("Categories", [("Adult websites", "Blocked", BAD), ("Social media websites", "30m a day · 8m today", MUTED),
                        ("Gambling websites", "This has no rules.", MUTED)]),
        ("Your browsers", [("Chrome", "Works", ACC), ("Firefox", "Works", ACC)]),
    ]
    y = 172
    for head, items in sections:
        s += t(24, y, head.upper(), 12, 700, MUTED, extra='letter-spacing="1.2"')
        y += 10
        s += card(16, y, 328, 54 * len(items), SURF, 18)
        for i, (name, sub, col) in enumerate(items):
            yy = y + i * 54
            if i:
                s += f'<line x1="32" y1="{yy}" x2="328" y2="{yy}" stroke="{LINE}"/>'
            if head == "Your browsers":
                s += avatar(28, yy + 11, name, 32)
            else:
                s += r(28, yy + 11, 32, 32, 9, SURF2) + globe(44, yy + 27, 9, ACC)
            s += t(74, yy + 24, name, 15, 600) + t(74, yy + 42, sub, 12, 400, col)
        y += 54 * len(items) + 28
    s += nav("Websites")
    svg("17-websites.svg", s)


# ---------- 18 Website cover ----------
def website_cover():
    s = status_bar()
    s += r(16, 44, 328, 44, 22, SURF2) + t(40, 71, "instagram.com", 14, 400, MUTED)
    s += '<defs><radialGradient id="g" cx="50%" cy="45%" r="70%"><stop offset="0" stop-color="#1D2350"/><stop offset="1" stop-color="#0B0D12"/></radialGradient></defs>'
    s += r(0, 100, W, 700, 0, "url(#g)")
    s += r(148, 150, 64, 64, 18, SURF2) + globe(180, 182, 18, ACC)
    s += t(180, 262, "You've used your 30m on", 22, 700, TXT, "middle") + t(180, 290, "Social media websites.", 22, 700, TXT, "middle")
    s += t(180, 322, "It opens again at 12:00 AM.", 14, 400, MUTED, "middle")
    s += button(24, 350, 312, "Go back")
    s += t(180, 424, "To leave, go back or enter another address.", 12, 400, MUTED, "middle")
    s += button(24, 440, 312, "Earn an override", "outline")
    s += t(180, 520, "You have 2 app overrides left this week.", 13, 400, DIM, "middle")
    s += t(180, 562, "Emergency", 14, 600, BAD, "middle")
    svg("18-website-cover.svg", s)


for fn in (today, apps, app_rules, breather, times_up, reason, slider, tap_order, lockdown,
           lockdown_schedule, plan, settings, guard, widgets,
           over_limit, emergency, websites, website_cover):
    fn()
print("done")
