import subprocess,re,time,os
os.makedirs('shots',exist_ok=True)
def adb(*a): return subprocess.run(['adb',*a],capture_output=True)
def dump():
    for _ in range(4):
        adb('shell','uiautomator','dump','/sdcard/u.xml'); x=adb('shell','cat','/sdcard/u.xml').stdout.decode()
        if '<node' in x: return x
        time.sleep(1)
    return ''
def find(t):
    for n in reversed(re.findall(r'<node [^>]*>',dump())):
        if f'text="{t}"' in n or f'content-desc="{t}"' in n:
            x1,y1,x2,y2=map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups()); return x1,y1,x2,y2
def tap(t,wait=12):
    for _ in range(wait):
        b=find(t)
        if b: adb('shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)); print('tapped',t); time.sleep(1); return b
        time.sleep(1)
    print('NOT FOUND',t,re.findall(r'(?:text|content-desc)="([^"]+)"',dump())); shot('missing'); return None
n=0
def shot(name):
    global n; n+=1; open(f'shots/{n:02d}-{name}.png','wb').write(adb('exec-out','screencap','-p').stdout); print('shot',name)
adb('logcat','-c'); print(adb('install','PhoneMouse.apk').stdout.decode()); adb('shell','am','start','-n','com.phonemouse.app/.MainActivity'); time.sleep(6)
shot('welcome'); tap('Find my Mac'); tap('Not listed? Enter its IP address'); shot('find'); tap('Test Mac'); 
for d in '111111': tap(d)
time.sleep(2); shot('wrong')
for d in '482915': tap(d)
time.sleep(3); shot('pad')
b=find('Trackpad') or print(dump()) or [0,600,1080,1900]; cx,cy=(b[0]+b[2])//2,(b[1]+b[3])//2
adb('shell','input','tap',str(cx-100),str(cy)); time.sleep(.6); adb('shell','input','swipe',str(cx-200),str(cy),str(cx+60),str(cy+100),'300'); time.sleep(.5); shot('moved')
s=find('Scroll bar'); adb('shell','input','swipe',str((s[0]+s[2])//2),str(cy),str((s[0]+s[2])//2),str(cy+200),'400'); shot('scrolled')
tap('Show gestures'); shot('gestures'); tap('Hide gestures'); tap('Keyboard'); adb('shell','input','text','hello'); time.sleep(1); shot('keys'); tap('Copy')
adb('shell','input','keyevent','4'); time.sleep(1); adb('shell','input','keyevent','4'); time.sleep(1); tap('Windows'); tap('Settings'); shot('settings'); tap('Copy Mac clipboard to phone'); shot('clip'); tap('Back')
adb('shell','input','keyevent','3'); time.sleep(2); adb('shell','am','start','-n','com.phonemouse.app/.MainActivity'); time.sleep(4); shot('reconnected')
subprocess.run(['pkill','-f','TryMac']); time.sleep(7); shot('unreachable')
open('shots/logcat.txt','wb').write(adb('logcat','-d','*:E').stdout); x=adb('logcat','-d','-s','AndroidRuntime').stdout.decode(); print(x[-3000:])
