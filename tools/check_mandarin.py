"""Rebuild the packaged pinyin table in memory from a user-supplied Unicode 17.0 ZIP."""
import hashlib
from pathlib import Path
import struct
import sys
import unicodedata
import zipfile

raw=Path(sys.argv[1])
if hashlib.sha256(raw.read_bytes()).hexdigest()!="f7a48b2b545acfaa77b2d607ae28747404ce02baefee16396c5d2d7a8ef34b5e":
    raise SystemExit("Expected the original Unicode 17.0 Unihan.zip")

table=['']*(0xa000-0x3400)
with zipfile.ZipFile(raw) as z:
 assert z.testzip()==None
 for row in z.read('Unihan_Readings.txt').decode().splitlines():
  if '\tkMandarin\t' not in row:continue
  cp,k,value=row.split('\t')
  n=int(cp[2:],16)
  if 0x3400<=n<0xa000:
   word=''.join(c for c in unicodedata.normalize('NFD',value.split()[0].lower()) if 'a'<=c<='z')
   table[n-0x3400]=word
words=sorted(set(table));ids={w:i for i,w in enumerate(words)}
assert words[0]=='' and table[ord('星')-0x3400]=='xing'
data=struct.pack('>H',len(words))+b''.join(struct.pack('>H',len(w))+w.encode() for w in words)+b''.join(struct.pack('>H',ids[w]) for w in table)

target=Path(__file__).resolve().parents[1]/"app/src/main/assets/mandarin.dat"
if data!=target.read_bytes():
    raise SystemExit("Dictionary mismatch")
print("OK: mandarin.dat",len(data),"bytes")
