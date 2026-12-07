"""The SIDAmp lightning bolt.
SPRITE: multicolour bolt (mockup C) as 4 sprites in a 2x2 grid, 256 bytes:
  sprite colour = yellow body, $D025 = white top/left edge, $D026 = orange bottom/right shade.
CHARBOLT: the character-set bolt (mockup #6, 5x5 quarter blocks), kept for screens where
sprites can't go."""
from PIL import Image, ImageDraw
POLY = [(23,0),(40,0),(27,15),(38,15),(9,40),(17,22),(5,22)]     # 40x40 px box
def mask():
    ss=8; w,h=20,40
    im=Image.new('L',(w*ss,h*ss),0)
    ImageDraw.Draw(im).polygon([(x/2*ss,y*ss) for x,y in POLY],fill=255)
    p=im.resize((w,h),Image.BOX).load()
    return [[1 if p[x,y]>110 else 0 for x in range(w)] for y in range(h)]
def pixels():
    """20x40 multicolour pixels: 0 none, 1 white ($D025), 2 yellow (sprite), 3 orange ($D026)"""
    m=mask(); g=lambda x,y: m[y][x] if 0<=x<20 and 0<=y<40 else 0
    out=[]
    for y in range(40):
        row=[]
        for x in range(20):
            if not m[y][x]: c=0
            elif not g(x-1,y) or not g(x,y-1): c=1
            elif not g(x+1,y) or not g(x,y+1): c=3
            else: c=2
            row.append(c)
        out.append(row)
    return out
def sprites():
    px=pixels(); data=b''
    for sy in (0,21):
        for sx in (0,12):
            blk=bytearray(64)
            for r in range(21):
                for c in range(12):
                    y,x=sy+r,sx+c
                    v=px[y][x] if y<40 and x<20 else 0
                    blk[r*3+c//4] |= v << (6-2*(c%4))
            data+=bytes(blk)
    return data     # order: top-left, top-right, bottom-left, bottom-right
CHARBOLT=["......###.", ".....###..", "....###...", "...###....", "..#######.",
          "......###.", ".....###..", "....###...", "...###....", "..##......"]
if __name__=='__main__':
    for row in pixels(): print(''.join(' .#o'[v] for v in row))
    print(len(sprites()))

def setup_asm(p):
    """6502 source: put the 4 bolt sprites at X = sx, Y = sy (labels {p}sx/{p}sy, 1 byte each)
    and switch them on. Pointers and data are set up by the caller."""
    return f'''
{p}set:  lda {p}sx
        sta $D000
        sta $D004
        clc
        adc #24
        sta $D002
        sta $D006
        lda {p}sy
        sta $D001
        sta $D003
        clc
        adc #21
        sta $D005
        sta $D007
        lda #0
        sta $D010
        sta $D017
        sta $D01B
        sta $D01D
        lda #1
        sta $D025
        lda #8
        sta $D026
        lda #7
        sta $D027
        sta $D028
        sta $D029
        sta $D02A
        lda #$0F
        sta $D01C
        sta $D015
        rts
'''
def data_asm(label):
    d = sprites()
    return f'{label}:\n' + '\n'.join('        .byte ' + ','.join(map(str, d[i:i+16])) for i in range(0, 256, 16))

# quarter-block glyphs (screen codes) indexed by the 2x2 pixel mask (TL, TR, BL, BR)
QUAD = {(0,0,0,0):32,(0,0,0,1):108,(0,0,1,0):123,(0,0,1,1):98,(0,1,0,0):124,(0,1,0,1):225,(0,1,1,0):255,(0,1,1,1):254,
        (1,0,0,0):126,(1,0,0,1):127,(1,0,1,0):97,(1,0,1,1):252,(1,1,0,0):226,(1,1,0,1):251,(1,1,1,0):236,(1,1,1,1):160}
def char_cells():
    """the 5x5 character bolt (#6) as screen codes"""
    px = CHARBOLT
    return [[QUAD[tuple(1 if px[2*r+dy][2*c+dx] == '#' else 0 for dy in (0, 1) for dx in (0, 1))] for c in range(5)] for r in range(5)]
def sc2pet(s):
    """screen code -> PETSCII byte sequence for PRINT (reverse cells get RVS on/off)"""
    b = s & 127
    p = b + 64 if b < 32 else (b if b < 64 else (b + 128 if b < 96 else b + 64))
    return [18, p, 146] if s & 128 else [p]
