"""Independent media QA using decoded colors, timestamps and PCM. No Framechanics code.
Prints JSON to standard output, exits nonzero on a failed fixture invariant.
Requires Python 3.10+, NumPy, FFmpeg and FFprobe. Does not modify the clips.
"""
import json, hashlib, subprocess as sp
from pathlib import Path
import numpy as np
ROOT=Path(__file__).resolve().parent.parent

def require(ok,why):
    if not ok: raise ValueError(why)

def sha(data):
    return hashlib.sha256(data).hexdigest()

def fit(t,x,mask):
    return float(np.polyfit(t[mask], x[mask], 1)[0])

def check(file):
    meta=json.loads(sp.check_output(['ffprobe','-v','error','-show_streams','-of','json',str(file)]))
    v,a=meta['streams']
    require((v['codec_name'],v['width'],v['height'],a['codec_name'],int(a['sample_rate']),a['channels'])==
            ('h264',640,360,'aac',48000,1),'Unexpected formats')
    require(all(float(s['start_time'])==0 and float(s['duration'])==3 for s in (v,a)),'Unexpected timeline')
    z=json.loads(sp.check_output(['ffprobe','-v','error','-select_streams','v:0','-show_frames',
           '-show_entries','frame=best_effort_timestamp_time','-of','json',str(file)]))
    t=np.array([float(f['best_effort_timestamp_time']) for f in z['frames']])
    require(len(t)==90 and np.allclose(t,np.arange(90)/30,rtol=0,atol=1e-6),'Frame timing mismatch')
    cmd=['ffmpeg','-nostdin','-v','error','-threads','1','-i',str(file)]
    video_hash=sha(sp.check_output(cmd+['-map','0:v:0','-c:v','copy','-f','h264','-']))
    audio_hash=sha(sp.check_output(cmd+['-map','0:a:0','-c:a','copy','-f','adts','-']))
    pcm=np.frombuffer(sp.check_output(cmd+['-map','0:a:0','-f','f32le','-']),dtype='<f4')[:144000]
    require(len(pcm)==144000 and np.all(np.isfinite(pcm)) and 0.1<abs(pcm).max()<1,'PCM check failed')
    power=np.mean(pcm.astype(float).reshape(-1,480)**2,axis=1)
    peak_bin=int(np.argmax(power))
    require(peak_bin==(190 if file.stem=='B' else 150),'Unexpected RMS bin')
    onset=int(np.flatnonzero(abs(pcm)>0.10*abs(pcm).max())[0])
    seg=pcm[onset:onset+12000]
    freq=int(np.argmax(abs(np.fft.rfft(seg*np.hanning(len(seg)),n=48000))))
    offset=onset/48000.0
    require(abs(freq-1000)<=1 and abs(offset-(1.9 if file.stem=='B' else 1.5))<=.002,'Sound mismatch')
    out={'sha256':sha(file.read_bytes()),'h264_sha256':video_hash,'aac_sha256':audio_hash,
         'frames':len(t),'rms_peak_10ms_interval_ms':[peak_bin*10,peak_bin*10+10],'decoded_onset_s':round(offset,6),'decoded_dominant_Hz':freq}
    pts=[]
    peak=0
    with sp.Popen(cmd+['-map','0:v:0','-pix_fmt','rgb24','-f','rawvideo','-'],stdout=sp.PIPE) as pipe:
        for _ in t:
            pixels=np.frombuffer(pipe.stdout.read(640*360*3),dtype='u1').reshape((360,640,3))
            peak=max(peak,int(pixels.max()))
            r,g,b=np.moveaxis(pixels,2,0)
            masks=[(r<105)&(g>165)&(b>135),(r>190)&(g>100)&(b<115)]
            if file.stem=='D':
                require(not any(m.any() for m in masks),'Detected color in dark control')
                continue
            require(all(m.sum()>1200 for m in masks),'Weak disk masks')
            pts.append([np.where(m)[1].mean()+0.5 for m in masks])
        require(pipe.stdout.read()==b'' and pipe.wait()==0,'Unclean frame decode')
    if file.stem=='D':
        require(peak<=6,'Dark control too bright')
        out.update({'max_8bit_channel':peak})
        return out
    centers=np.asarray(pts)
    gap=centers[:,1]-centers[:,0]
    closest=int(np.argmin(gap))
    require(closest==45 and abs(gap[closest]-56)<1,'Closest approach mismatch')
    before=t<t[closest]-0.05
    after=t>t[closest]+0.05
    speeds=np.array([[fit(t,x,m) for m in (before,after)] for x in centers.T])
    deltas=speeds[:,1]-speeds[:,0]
    ratio=-deltas[1]/deltas[0]
    rebound=(speeds[1,1]-speeds[0,1])/(speeds[0,0]-speeds[1,0])
    require(abs(ratio-(1.0 if file.stem=='C' else 2.0))<.01 and abs(rebound-.5)<.01,'Kinematics mismatch')
    out.update({'minimum_center_gap_s':float(t[closest]),'horizontal_px_per_s_at_640x360':
            {'teal_before_after':speeds[0].round(3).tolist(),'orange_before_after':speeds[1].round(3).tolist()},
            'derived_ideal_teal_over_orange':round(float(ratio),5),'derived_speed_ratio_out_over_in':round(float(rebound),5)})
    return out

def main():
    results={k:check(ROOT/'media'/(k+'.mp4')) for k in 'ABCD'}
    a,b,c,d=results.values()
    require(a['h264_sha256']==b['h264_sha256'],'A and B must share encoded video')
    require(a['aac_sha256']==c['aac_sha256']==d['aac_sha256'],'A, C and D must share encoded audio')
    shift=round(b['decoded_onset_s']-a['decoded_onset_s'],6)
    require(abs(shift-.4)<.002,'Audio shift mismatch')
    print(json.dumps({'scope':'Synthetic test media verification only. No Android or physical tests.',
        'audio_definition':'First decoded sample above 10 percent of peak magnitude, on 48 kHz timeline. Codec dependent.',
        'video_definition':'Independent color centroid fits excluding 50 ms around closest approach. Only for these renders.',
        'shared_h264':['A','B'],'shared_aac':['A','C','D'],'decoded_B_minus_A_s':shift,
        'inputs':results},indent=2))
if __name__=='__main__': main()
