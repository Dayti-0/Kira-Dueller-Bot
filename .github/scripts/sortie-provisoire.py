"""Provisoire : fait sortir le film, les photos et les mesures par le journal, en base64."""
import base64, glob, gzip, os, re, subprocess, sys

folder = sys.argv[1]
out = os.path.join(folder, "sortie")
os.makedirs(out, exist_ok=True)

def read(name):
    try:
        return open(os.path.join(folder, name)).read()
    except OSError:
        return ""

print(read("ffmpeg.log")[-2000:])
window = read("fenetre.txt")
print(window)
x = re.search(r"Absolute upper-left X:\s*(-?\d+)", window)
y = re.search(r"Absolute upper-left Y:\s*(-?\d+)", window)
x, y = (int(x.group(1)), int(y.group(1))) if x and y else (160, 150)
start = float(read("debut.txt") or 0)
video = os.path.join(folder, "ecran.mkv")

for path in sorted(glob.glob(os.path.join(folder, "essai", "film-*.csv"))):
    name = os.path.basename(path)[:-4]
    lines = open(path).read().split("\n")
    with gzip.open(os.path.join(out, name + ".csv.gz"), "wt") as f:
        f.write("\n".join(lines))
    first, last = (float(lines[i].split(",")[0]) / 1000 - start for i in (0, -1))
    subprocess.run([
        "ffmpeg", "-nostdin", "-loglevel", "error", "-y", "-ss", "%.2f" % max(0, first), "-t", "%.2f" % (last - first), "-i", video,
        "-vf", "crop=1280:720:%d:%d" % (x, y), "-c:v", "libx264", "-preset", "medium", "-crf", "27", "-maxrate", "2500k", "-bufsize", "5000k",
        "-pix_fmt", "yuv420p", "-movflags", "+faststart", os.path.join(out, name + ".mp4")
    ])
for path in sorted(glob.glob(os.path.join(folder, "essai", "film-*.blocks"))):
    with gzip.open(os.path.join(out, os.path.basename(path) + ".gz"), "wt") as f:
        f.write(open(path).read())
for path in sorted(glob.glob(os.path.join(folder, "essai", "*.png"))):
    name = os.path.basename(path)[:-4]
    subprocess.run(["ffmpeg", "-nostdin", "-loglevel", "error", "-y", "-i", path, "-q:v", "4", os.path.join(out, name + ".jpg")])

for path in sorted(glob.glob(os.path.join(out, "*"))):
    data = base64.b64encode(open(path, "rb").read()).decode()
    print("@@FICHIER", os.path.basename(path), len(data))
    for i in range(0, len(data), 6000):
        print("@@", data[i:i + 6000], sep="")
    print("@@FIN")
