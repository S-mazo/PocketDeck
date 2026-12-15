from pathlib import Path
import math
import struct
import zlib

OUT = Path(__file__).resolve().parent
SIZES = (16, 20, 24, 32, 40, 48, 64, 128, 256)

def rounded(x, y, l, t, r, b, radius):
    dx = max(l + radius - x, 0, x - (r - radius))
    dy = max(t + radius - y, 0, y - (b - radius))
    return dx * dx + dy * dy <= radius * radius

def rgbmix(a, b, t):
    return tuple(round(v + (w-v)*t) for v, w in zip(a, b))

def sample(x, y):
    if not rounded(x,y,.045,.045,.955,.955,.20):
        return (0,0,0,0)
    edge = not rounded(x,y,.075,.075,.925,.925,.17)
    base = (85, 71, 145) if edge else rgbmix((36,27,63), (18,19,40), y)
    for l,t,alpha in ((.23,.23,.95),(.535,.23,.78),(.23,.535,.68)):
        if rounded(x,y,l,t,l+.235,t+.235,.047):
            return (*rgbmix(base,(217,203,255),alpha),255)
    # Slightly rounded play triangle remains distinct at tray scale.
    if .558 <= x <= .782 and abs(y-.654) <= .13*(.782-x)/.224:
        return (*rgbmix((174,147,255),(126,233,221),(x-.558)/.224),255)
    return (*base,255)

def raster(n):
    factor = 4
    rgba = bytearray()
    for y in range(n):
        for x in range(n):
            pixels = [sample((x+(xx+.5)/factor)/n,(y+(yy+.5)/factor)/n)
                      for yy in range(factor) for xx in range(factor)]
            coverage = sum(pixel[3] > 0 for pixel in pixels)
            if not coverage:
                rgba.extend((0,0,0,0))
                continue
            rgba.extend(round(sum(p[c] for p in pixels if p[3])/coverage) for c in range(3))
            rgba.append(round(255*coverage/(factor*factor)))
    return bytes(rgba)

def png(n, rgba):
    def chunk(tag, data):
        return struct.pack('>I',len(data))+tag+data+struct.pack('>I',zlib.crc32(tag+data))
    rows = b''.join(b'\0'+rgba[y*n*4:(y+1)*n*4] for y in range(n))
    return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',n,n,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(rows,9))+chunk(b'IEND',b'')

if __name__ == '__main__':
    offset = 6 + 16*len(SIZES)
    entries = bytearray(struct.pack('<HHH',0,1,len(SIZES)))
    images = bytearray()
    for n in SIZES:
        rgba = raster(n)
        if n == 32:
            (OUT/'pocketdeck-tray.rgba').write_bytes(rgba)
        icon = png(n,rgba)
        entries += struct.pack('<BBBBHHII',n % 256,n % 256,0,0,1,32,len(icon),offset)
        images += icon
        offset += len(icon)
    (OUT/'pocketdeck.ico').write_bytes(entries+images)
