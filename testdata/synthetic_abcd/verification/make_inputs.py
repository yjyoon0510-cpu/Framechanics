"""Recreate four synthetic phone inputs. Needs Python 3.10+, Pillow and FFmpeg.
The generated inputs are ordinary MP4 files, with no answer labels or subtitle tracks.
Different encoders and software versions can produce different file hashes.
"""
from pathlib import Path
from PIL import Image, ImageDraw
import subprocess as sp
import tempfile
import math, wave
from array import array
import sys

WIDTH, HEIGHT, FPS = 640, 360, 30
SR = 48000
S = 4
BASE = (14, 26, 42)
TEAL = (38, 220, 197)
GOLD = (255, 173, 72)
OUT = Path(__file__).resolve().parent.parent / "media"

def canvas():
    im = Image.new("RGB",(WIDTH*S, HEIGHT*S), BASE)
    draw = ImageDraw.Draw(im)
    for x in range(0, WIDTH, 40):
        draw.line((x*S, 0, x*S, HEIGHT*S), fill=(27, 41, 58),width=S)
    for y in range(20, HEIGHT, 40):
        draw.line((0, y*S, WIDTH*S, y*S), fill=(27, 41, 58), width=S)
    for x in range(20, WIDTH, 10):
        h = 14 if (x%100==20) else 8 if (x%50==20) else 4
        ink = (114, 136, 153) if h>8 else (62, 83, 103)
        for y,d in [(74,1),(286,-1)]:
            draw.line((x*S, y*S, x*S,(y+d*h)*S), fill=ink,width=S if h<10 else 2*S)
    for x in range(20,WIDTH,20):
        draw.ellipse(((x-1)*S,179*S,(x+1)*S,181*S),fill=(60, 83, 101))
    return im

def puck(draw,x,color,vertical):
    # Each puck carries contrasting marks that travel rigidly with its center.
    y=180
    def dot(cx,cy,r,ink):
        draw.ellipse(((cx-r)*S,(cy-r)*S,(cx+r)*S-1,(cy+r)*S-1),fill=ink)
    dot(x,y,28,color)
    dot(x,y,19,BASE)
    dot(x,y,16,color)
    for sign in (-1,1):
        dot(x+sign*8*(not vertical), y+sign*8*vertical,4,BASE)

def video(out,kind):
    bg=canvas()
    proc=sp.Popen(['ffmpeg','-v','error','-y','-f','rawvideo','-pixel_format','rgb24',
        '-video_size','640x360','-framerate','30','-i','pipe:0','-an','-c:v','libx264',
        '-preset','medium','-threads','1','-profile:v','baseline','-level:v','3.0',
        '-crf','14','-g','30','-pix_fmt','yuv420p',str(out)],stdin=sp.PIPE)
    dark=Image.new("RGB",(WIDTH,HEIGHT),(2,2,2)).tobytes()
    for i in range(90):
        if kind=='dark':
            proc.stdin.write(dark)
            continue
        dt = i-45
        # Velocities in pixels per frame. Before, 5 and -3. After, 1 and 5 or -1 and 3.
        da,db = (5,-3) if dt<0 else (1,5) if kind=='heavy' else (-1,3)
        im=bg.copy()
        d=ImageDraw.Draw(im)
        puck(d,292+da*dt,TEAL,False)
        puck(d,348+db*dt,GOLD,True)
        proc.stdin.write(im.resize((WIDTH,HEIGHT),Image.Resampling.LANCZOS).tobytes())
    proc.stdin.close()
    if proc.wait():
        raise RuntimeError("H.264 encoding failed")

def sound(out,sample):
    pcm=array('h',[0])*(SR*3)
    for i in range(SR//3):
        t=i/SR
        pcm[sample+i]=round(21300*math.exp(-t/0.057)*math.sin(2*math.pi*1000*t))
    if sys.byteorder!='little': pcm.byteswap()
    with wave.open(str(out),'wb') as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())

def main():
    OUT.mkdir(exist_ok=True)
    if any((OUT/(k+'.mp4')).exists() for k in 'ABCD'):
        raise SystemExit('Use a fresh copy of this script in a separate verification folder to avoid overwriting sealed inputs.')
    with tempfile.TemporaryDirectory() as td:
        tmp=Path(td)
        for kind in ['heavy','equal','dark']:
            video(tmp/(kind+'.mp4'),kind)
        for label,start in [('first',72000),('later',91200)]:
            sound(tmp/(label+'.wav'),start)
        for name,kind,src in [('A','heavy','first'),('B','heavy','later'),('C','equal','first'),('D','dark','first')]:
            sp.run(['ffmpeg','-v','error','-y','-i',str(tmp/(kind+'.mp4')),'-i',str(tmp/(src+'.wav')),
                '-c:v','copy','-c:a','aac','-b:a','128k','-map_metadata','-1','-movflags','+faststart',
                str(OUT/(name+'.mp4'))],check=True)
if __name__=='__main__':
    main()
