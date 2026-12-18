"""PLACEHOLDER icon, drawn by a script Claude wrote. Modrinth bans AI-made icons (rule 6.2),
so replace it with a hand-drawn 32x32 icon before publishing.

Draws a villager face and an emerald as 32x32 pixel art and saves it scaled up (nearest neighbour).
Run: python art/make_icon.py   ->  src/main/resources/assets/villager-trade-finder/icon.png (512x512)
"""
from pathlib import Path
from PIL import Image

N = 32
img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
px = img.load()

def put(x, y, c):
    if 0 <= x < N and 0 <= y < N:
        px[x, y] = c

def rect(x0, y0, x1, y1, c):  # inclusive
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            put(x, y, c)

def outline(colours, out):
    shape = {(x, y) for y in range(N) for x in range(N) if px[x, y] in colours}
    for (x, y) in shape:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if (x + dx, y + dy) not in shape:
                put(x + dx, y + dy, out)

# --- tile: dark slate gradient, rounded corners, amber rim (same family as Anvil Order)
top, bot = (34, 39, 50), (18, 21, 28)
for y in range(N):
    t = y / (N - 1)
    c = tuple(round(top[i] * (1 - t) + bot[i] * t) for i in range(3)) + (255,)
    for x in range(N):
        put(x, y, c)
for (x, y) in [(0,0),(1,0),(0,1),(31,0),(30,0),(31,1),(0,31),(1,31),(0,30),(31,31),(30,31),(31,30)]:
    put(x, y, (0, 0, 0, 0))
RIM = (242, 169, 59, 255)
for i in range(2, 30):
    put(i, 0, RIM); put(i, 31, RIM); put(0, i, RIM); put(31, i, RIM)
put(1, 1, RIM); put(30, 1, RIM); put(1, 30, RIM); put(30, 30, RIM)

OUT = (14, 16, 21, 255)

# --- villager face, slightly left of centre: tall head, unibrow, green eyes, long nose
SK, SKL, SKD = (189, 139, 106, 255), (214, 166, 132, 255), (150, 104, 76, 255)
HAIR = (92, 60, 40, 255)
EYE_W, EYE_G = (240, 240, 240, 255), (46, 150, 70, 255)
NOSE, NOSED = (171, 120, 88, 255), (128, 86, 60, 255)
rect(5, 5, 20, 25, SK)                 # head
rect(5, 5, 5, 25, SKL); rect(6, 5, 20, 5, SKL)   # light from top-left
rect(20, 6, 20, 25, SKD); rect(5, 25, 20, 25, SKD)
rect(5, 5, 20, 7, HAIR)                # hair line
rect(7, 10, 18, 10, HAIR)              # unibrow
rect(7, 12, 9, 13, EYE_W); rect(9, 12, 9, 13, EYE_G)     # left eye
rect(16, 12, 18, 13, EYE_W); rect(16, 12, 16, 13, EYE_G) # right eye
rect(11, 11, 14, 21, NOSE)             # nose
rect(11, 11, 11, 21, SK); rect(14, 12, 14, 21, NOSED); rect(11, 21, 14, 21, NOSED)
rect(9, 23, 16, 23, SKD)               # mouth shadow
outline((SK, SKL, SKD, HAIR, EYE_W, EYE_G, NOSE, NOSED), OUT)

# --- emerald, lower right, overlapping the face a little
E1, E2, E3, E4 = (20, 120, 60, 255), (35, 170, 85, 255), (90, 220, 130, 255), (200, 255, 215, 255)
gem = [
    "....##....",
    "...#ab#...",
    "..#abbc#..",
    ".#abbbcc#.",
    "#abbbbccc#",
    "#abbbbccc#",
    ".#bbbccc#.",
    "..#bccc#..",
    "...#cc#...",
    "....##....",
]
colour = {"a": E4, "b": E3, "c": E2, "#": E1}
ox, oy = 19, 18
for y, row in enumerate(gem):
    for x, ch in enumerate(row):
        if ch in colour:
            put(ox + x, oy + y, colour[ch])
outline((E1, E2, E3, E4), OUT)

# --- sparkle beside the emerald
for (x, y) in [(27, 15), (17, 27)]:
    put(x, y, E4); put(x - 1, y, E3); put(x + 1, y, E3); put(x, y - 1, E3); put(x, y + 1, E3)

root = Path(__file__).resolve().parent
out = root.parent / "src/main/resources/assets/villager-trade-finder/icon.png"
img.resize((512, 512), Image.NEAREST).save(out)
img.save(root / "icon-32.png")
print("saved", out)
