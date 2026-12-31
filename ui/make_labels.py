"""Pre-render the small pre-game UI. Re-run only after changing its Chinese labels."""
from pathlib import Path
import struct,sys
from PIL import Image,ImageDraw,ImageFont
root=Path(__file__).resolve().parents[1]
font=ImageFont.truetype(sys.argv[1] if len(sys.argv)>1 else '/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc',22,index=2)
assert font.getname()==('Noto Sans CJK SC','Bold')
paths=[root/'src/pb/Dashboard.java']+[root/'bb/pb'/f'{name}.java' for name in ('Bench','SaveMenu','SaveArchive','BootMenu','GameFiles','Atlas','SettingsMenu','Updater','BattleLog','AudioLog')]
chars=''.join(sorted({c for p in paths for c in p.read_text('utf-8') if ord(c)>127}))
codes=chars.encode()
data=bytearray(struct.pack('>H',len(codes))+codes)
for ch in chars:
    mask=Image.new('L',(24,24))
    ImageDraw.Draw(mask).text((1,-5),ch,font=font,fill=255)
    px=mask.tobytes()
    for i in range(0,len(px),4):
        data.append(sum(((px[i+j]+42)//85)<<(6-2*j) for j in range(4)))
(root/'ui/labels.mask').write_bytes(data)
print(len(chars),'menu characters,',len(data),'bytes')

# Optional second argument is the OFL Ma Shan Zheng font used for the heading.
if len(sys.argv)>2:
    face=ImageFont.truetype(sys.argv[2],65)
    title="仙剑奇侠传"
    paper=Image.new("RGBA",(344,84))
    ink=ImageDraw.Draw(paper)
    for offset,color,stroke in [(3,"#171832",2),(0,"#301f37",1),(0,"#ffe5a4",0)]:
        ink.text((171,40+offset),title,font=face,fill=color,anchor="mm",stroke_width=stroke)
    paper.save(root/'ui/title.png',optimize=True)
