"""Pass a private PAL_DOS.zip or DataN directory. Only temporary copies are used."""
import os,sys,subprocess,tempfile,shutil,zipfile
from pathlib import Path
source=Path(sys.argv[1]).resolve()
from run import DEPS, jar, build, descriptor, buildjava
cp=os.pathsep.join(map(str,[DEPS/'microemulator-2.0.4.jar',DEPS/'microemu-jsr-75-2.0.4.jar',jar]))
with tempfile.TemporaryDirectory(dir=build) as d:
    home=Path(d)
    bins=home/'tests'
    hq=embedded=voc=False
    if source.is_file():
        with zipfile.ZipFile(source) as package:
            hq='PBHQ.DAT' in package.namelist()
            voc=any(Path(name).name.upper()=='VOC.MKF' for name in package.namelist())
            embedded=any(Path(name).name.upper()=='MIDI.MKF' for name in package.namelist())
    sources=['tests/Emu.java','tests/PixelTest.java','tests/Maps.java','tests/Field.java','tests/Sweep.java']
    trace='--battle-log' in sys.argv[2:]
    recovery='--recover-066' in sys.argv[2:]
    if recovery:
        assert embedded and voc and os.getenv('PB_PREVIOUS_DIR') and not trace
    if trace:
        assert hq and voc and not os.getenv('PB_PREVIOUS_DIR')
        sources.append('tests/DeviceInfo.java')
    score='--score' in sys.argv[2:]
    if score:
        assert hq and voc and not os.getenv('PB_PREVIOUS_DIR')
        sources.append('tests/StreamingBufferControl.java')
    settings='--settings' in sys.argv[2:]
    natural='--natural' in sys.argv[2:]
    if natural:
        if any(a not in ('--natural','--campaign','--train','--steady','--bb9900') for a in sys.argv[2:]):
            sys.exit('--natural is incompatible with diagnostic routes')
        sys.argv.extend(['--campaign','--train','--steady'])
    playback='--transitions' in sys.argv[2:] or '--movies' in sys.argv[2:] or settings or trace or recovery or score or '--vm' in sys.argv[2:] or '--campaign' in sys.argv[2:]
    if playback:sources.extend(['tests/VmPlayback.java','tests/MovieTest.java','tests/TransitionTest.java','tests/HarborTest.java','tests/DuelTest.java','tests/GrowthTest.java','tests/CampaignTest.java','tests/SideTest.java','tests/NaturalWalk.java','tests/Commands.java','tests/BattleLogTest.java'])
    story='--story' in sys.argv[2:]
    if story:sources.append('tests/StoryTest.java')
    if playback:sources.extend(['tests/ScoreTest.java','tests/SettingsTest.java','tests/FieldHints.java'])
    if hq or embedded or voc:sources.append('tests/Manager.java')
    buildjava(bins,cp,sources)
    root=home/'store/home/user/PALBerry'
    root.mkdir(parents=True)
    if source.is_file():shutil.copyfile(source,root/'PAL_DOS.zip')
    else:
        data=root/'Data1'
        data.mkdir()
        for name in 'MAP.MKF GOP.MKF MGO.MKF PAT.MKF FBP.MKF RNG.MKF RGM.MKF SSS.MKF M.MSG WORD.DAT DATA.MKF BALL.MKF WOR16.ASC WOR16.FON READY.TXT'.split():
            if name in ('FBP.MKF','RNG.MKF') and (os.getenv("PB_NO_INTRO")=="true" or not (source/name).exists()):continue
            shutil.copyfile(source/name,data/name)
    fallback='--fallback' in sys.argv[2:]
    if fallback:
        assert source.is_dir()
        (root/'PAL_DOS.zip').write_bytes(b'broken ZIP')
    try:
        sweep='--sweep' in sys.argv[2:]
        for restart in (('false',) if sweep or (playback and not os.getenv("PB_PREVIOUS_DIR")) else ('false','true')):
            old=os.getenv('PB_PREVIOUS_DIR') if (story or playback) and restart=='false' else None
            active=Path(old).resolve()/descriptor.name if old else descriptor
            if trace or score:
                # The MicroEmulator MIDlet loader cannot see desktop net.rim
                # classes. Add a fake sensor to a disposable test copy only.
                active=home/descriptor.name
                shutil.copyfile(descriptor,active)
                target=active.with_suffix('.jar')
                shutil.copyfile(jar,target)
                sensor='net/rim/device/api/'+('media/control/StreamingBufferControl.class' if score else 'system/DeviceInfo.class')
                with zipfile.ZipFile(target,'a') as isolated:
                    assert sensor not in isolated.namelist()
                    isolated.write(bins/sensor,sensor)
            active_cp=cp.replace(str(jar),str(active.with_suffix('.jar'))) if old else cp
            flags=['java',*['-Dpb.'+key+'='+str('--'+arg in sys.argv[2:]).lower()
                    for key,arg in [('transitions','transitions'),('movies','movies'),('natural','natural'),('bb9900','bb9900'),('score','score'),('paged','paged'),('cueClock','cue-clock'),('world','campaign'),('duel','duel'),('sprites','sprites'),('ending','ending'),
                        ('audit','audit'),('steady','steady'),('no','no'),('links','links'),('paths','paths'),('train','train'),('controls','controls')]],
                   # The phone reports a fixed heap. Host JVM ergonomics can
                   # otherwise shrink it below the score bank admission limit.
                   *(['-Xms'+str(int(os.getenv('PB_HEAP_MB',48)))+'m'] if score else []),
                   '-Xmx'+str(int(os.getenv('PB_HEAP_MB',48)))+'m','-Djava.awt.headless=true','-Duser.home='+d,
                   '-Dpb.diskRms='+os.getenv('PB_DISK_RMS','false'),'-Dpb.voc='+str(voc).lower(),'-Dpb.sweep='+str(sweep).lower(),'-Dpb.fallback='+str(fallback).lower(),
                   '-Dpb.noIntro='+os.getenv('PB_NO_INTRO','false'),'-Dpb.short='+os.getenv('PB_SHORT','false'),
                   '-Dpb.steps='+str(int(os.getenv('PB_STEPS',2500))),
                   '-Dpb.seed='+str(int(os.getenv('PB_SEED',9900))),
                   '-Dpb.restart='+restart,'-Dpb.old='+str(bool(old)).lower(),'-Dpb.jad='+str(active),
                   '-Dpb.zip='+str(source.is_file()).lower(),'-Dpb.embedded='+str(embedded).lower(),'-Dpb.music='+str(hq or bool(old) and embedded).lower(),'-cp',str(bins)+os.pathsep+active_cp,'VmPlayback' if playback else 'StoryTest' if story else 'Field']
            if recovery:
                if old:assert b'MIDlet-Version: 0.6.6' in active.read_bytes()
                stage='legacy' if old else 'upgraded'
                status=subprocess.run(['java','-Dpb.logTest='+stage,*flags[1:]],timeout=90).returncode
                assert status==(74 if old else 0),(stage,status)
            elif '--recover-player' in sys.argv[2:]:
                assert score and not old
                for mode in os.getenv("PB_ERRORS","direct error closed early prefetch stall fallback both clip-loop clip-state clip-end clip-error clip-close clip-gate clip-eof").split():
                    subprocess.run(['java','-Dpb.failure='+mode,*flags[1:]],check=True,timeout=55)
            elif settings:
                for stage in ('seed','edit','resume','restart'):
                    subprocess.run(['java','-Dpb.settings='+stage,*flags[1:]],check=True,timeout=90)
            elif trace:
                for stage,expected in [('cut',71),('restart',0),('fallback',72),('audio',73),('wav',0),('clean',0)]:
                    status=subprocess.run(['java','-Dpb.logTest='+stage,*flags[1:]],timeout=90).returncode
                    assert status==expected,(stage,expected,status)
            else:subprocess.run(flags,check=True,timeout=2400 if natural else 900 if sweep or playback else 320 if story else 160)
    finally:
        if os.getenv('PB_PRIVATE_FRAMES'):
            out=Path(os.environ['PB_PRIVATE_FRAMES'])
            out.mkdir(parents=True,exist_ok=True)
            for p in home.glob('*.png'):shutil.copyfile(p,out/p.name)
