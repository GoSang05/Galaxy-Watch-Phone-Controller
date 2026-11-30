package dev.galaxy.airmouse.core;

import java.net.Socket;
import java.util.Base64;

/** Invoked by desktop/test_interop.py. Talks to a recording receiver, never a real desktop. */
public final class LanInteropProbe {
    public static void main(String[] args) throws Exception {
        byte[] secret=Base64.getUrlDecoder().decode(System.getenv("AIR_MOUSE_INTEROP_KEY"));
        try(Socket socket=new Socket("127.0.0.1",Integer.parseInt(args[0]))) {
            socket.setSoTimeout(3000);
            LanSecure wire=LanSecure.Companion.connect(socket,secret,false);
            long t=System.nanoTime();
            wire.write(new Packet(Kind.HELLO,77,0,t,0,0,0,Packet.ACTIVE,-1));
            Packet hello=wire.read();
            long offset=hello.getTime()-(t+(System.nanoTime()-t)/2);
            Kind[] kinds={Kind.MOVE,Kind.SCROLL,Kind.ZOOM,Kind.CLICK,Kind.DOUBLE_CLICK,Kind.LONG_PRESS,Kind.RECENTS,Kind.HOME,Kind.BACK,Kind.STOP};
            long sequence=0;
            for(Kind kind:kinds) {
                Packet p=new Packet(kind,77,++sequence,System.nanoTime()+offset,0,.2f,-.3f,Packet.ACTIVE,-1);
                wire.write(p);
                Packet ack=wire.read();
                if(ack.getKind()!=Kind.STATUS || ack.getSequence()!=sequence || ack.getEcho()!=p.getTime() || (ack.getFlags()&Packet.REJECTED)!=0) throw new AssertionError("Interop acknowledgement failed: "+kind);
            }
            System.out.println("Kotlin/JVM <-> Windows/Python encrypted interop: 10 input kinds PASS");
        }
    }
}
