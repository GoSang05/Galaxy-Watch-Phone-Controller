"""Standalone cross-language integration test. No OS input is injected."""
import argparse
import os
import subprocess
import time
from lan_protocol import new_token, Kind
from receiver import Receiver


class RecordingInput:
    def __init__(self): self.kinds=[]
    def ready(self): return True
    def action(self, packet): self.kinds.append(packet.kind); return True
    def release(self): pass


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--java",default="java"); parser.add_argument("--classpath",required=True)
    args=parser.parse_args()
    token=new_token(); controller=RecordingInput()
    server=Receiver(token,controller,lambda _: None,port=0)
    server.start()
    try:
        until=time.monotonic()+3
        while not server.port and time.monotonic()<until: time.sleep(.01)
        assert server.port
        env=os.environ.copy(); env["AIR_MOUSE_INTEROP_KEY"]=token
        result=subprocess.run([args.java,"-cp",args.classpath,"dev.galaxy.airmouse.core.LanInteropProbe",str(server.port)],env=env,capture_output=True,text=True,timeout=15)
        if result.returncode: raise AssertionError(result.stderr)
        assert controller.kinds==[Kind.MOVE,Kind.SCROLL,Kind.ZOOM,Kind.CLICK,Kind.DOUBLE_CLICK,Kind.LONG_PRESS,Kind.RECENTS,Kind.HOME,Kind.BACK,Kind.STOP]
        print(result.stdout.strip())
    finally: server.stop()


if __name__=="__main__": main()
