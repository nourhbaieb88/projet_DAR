"""Montage de la video de presentation (diapositives + capture reelle de la demo + voix off).

Entrees (dans docs/video/) : slides/*.png, demo_raw.mp4, audio/*.wav (voix off), capture_start.txt, client.log
Sortie : docs/video/EventMaster_demo.mp4   (necessite ffmpeg dans le PATH)
"""
import re
import subprocess
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent / "docs" / "video"
OUT = ROOT / "segments"
OUT.mkdir(exist_ok=True)

V = ["-c:v", "libx264", "-preset", "medium", "-crf", "20", "-pix_fmt", "yuv420p", "-r", "25"]
A = ["-c:a", "aac", "-b:a", "160k", "-ar", "44100", "-ac", "2"]


def run(cmd):
    subprocess.run(cmd, check=True)


def dur(path):
    out = subprocess.check_output(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(path)])
    return float(out.decode().strip())


def slide(name, image, wav, pad=0.8):
    d = dur(ROOT / "audio" / wav) + pad
    out = OUT / f"{name}.mp4"
    run(["ffmpeg", "-y", "-loglevel", "error", "-loop", "1", "-framerate", "25", "-i", str(ROOT / "slides" / image),
         "-i", str(ROOT / "audio" / wav), "-t", f"{d:.2f}", "-vf", "scale=1920:1080,format=yuv420p",
         "-af", "apad", *V, *A, str(out)])
    return out, d


# --- decalage entre le debut de la capture et le debut du scenario (t0 ecrit par DemoRunner)
cap = int((ROOT / "capture_start.txt").read_text().strip())
t0 = int(re.search(r"t0=(\d+)", (ROOT / "client.log").read_text(errors="ignore")).group(1))
offset = (t0 - cap) / 1000.0          # instant du scenario dans la capture brute
TRIM = 3.0                              # on coupe avant l'apparition des fenetres
shift = offset - TRIM                   # temps video = temps script + shift
DEMO_LEN = 57.0

# voix off de la demo : (fichier, debut en secondes dans le segment demo)
voice = [("d1", 0.5), ("d2", 4.6), ("d3", 7.6), ("d4", 12.4), ("d5", 16.3), ("d6", 19.9), ("d7", 23.8),
         ("d8", 27.2), ("d9", 29.8), ("d10", 38.4), ("d11", 43.0), ("d12", 46.5)]
prev_end = 0
for name, start in voice:
    assert start >= prev_end - 0.01, f"chevauchement avant {name}"
    prev_end = start + dur(ROOT / "audio" / f"{name}.wav")
assert prev_end < DEMO_LEN, "voix off plus longue que la demo"

segs = []
s1, d1 = slide("1-titre", "slide-1-titre.png", "s1.wav")
s2, d2 = slide("2-architecture", "slide-2-architecture.png", "s2.wav")
segs += [s1, s2]

demo = OUT / "3-demo.mp4"
cmd = ["ffmpeg", "-y", "-loglevel", "error", "-ss", f"{TRIM}", "-t", f"{DEMO_LEN}", "-i", str(ROOT / "demo_raw.mp4")]
for name, _ in voice:
    cmd += ["-i", str(ROOT / "audio" / f"{name}.wav")]
parts = []
for i, (name, start) in enumerate(voice, start=1):
    ms = int(start * 1000)
    parts.append(f"[{i}:a]aresample=44100,aformat=channel_layouts=stereo,adelay={ms}|{ms}[a{i}]")
mix = "".join(f"[a{i}]" for i in range(1, len(voice) + 1))
flt = ";".join(["[0:v]pad=1920:1080:0:30:color=0x111827,format=yuv420p[v]"] + parts +
               [f"{mix}amix=inputs={len(voice)}:normalize=0,apad,atrim=0:{DEMO_LEN}[a]"])
cmd += ["-filter_complex", flt, "-map", "[v]", "-map", "[a]", *V, *A, str(demo)]
run(cmd)
segs.append(demo)

s3, d3 = slide("4-preuves", "slide-3-preuves.png", "s3.wav")
s4, d4 = slide("5-conclusion", "slide-4-conclusion.png", "s4.wav")
segs += [s3, s4]

lst = OUT / "list.txt"
lst.write_text("".join(f"file '{p.name}'\n" for p in segs))
final = ROOT / "EventMaster_demo.mp4"
run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", str(lst), "-c", "copy", str(final)])
total = d1 + d2 + DEMO_LEN + d3 + d4
print(f"video : {final}  duree ~ {total:.1f} s ({int(total // 60)}:{int(total % 60):02d})  decalage scenario = {offset:.2f}s")
