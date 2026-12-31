package pb;

import java.io.IOException;
import java.util.Random;

/** One running DOS script. No script expansion, recursive calls or heap allocation
 * in the dispatch loop. Each call to step consumes exactly one instruction. */
final class ScriptVm {
    static final int MORE=-2, END=-3;
    static final int FLOW=1,FIELD=2,PARTY=3,BATTLE=4,DISPLAY=5,INTERACTION=6,RESERVED=7,UNHANDLED=0;
    static final int DEPTH=12;
    private final byte[] bytes;
    private final int limit;
    private final Random random;
    private final int[] stack=new int[DEPTH*4];
    int pc,at,actor,a,b,c,resume;
    private int top;
    int iterations;
    private boolean automatic;

    ScriptVm(byte[] program,int events,Random random){
        bytes=program;limit=events;this.random=random;
    }
    void start(int address,int event,boolean auto)throws IOException{
        FieldData.check(event>=0 && event<limit);
        pc=address(address);actor=event;automatic=auto;
        at=top=resume=iterations=0;
    }
    int address(int n)throws IOException{
        FieldData.check(n>0 && n<bytes.length/8);
        return n;
    }
    int event(int n)throws IOException{
        if(n==65535)n=actor;
        FieldData.check(n>0 && n<limit);
        return n;
    }
    void branch(int target)throws IOException{
        if(target==0)pc=0;else pc=address(target);
    }
    void call(int target,int who)throws IOException{
        FieldData.check(top<stack.length && who>=0 && who<limit);
        stack[top++]=pc;stack[top++]=actor;
        stack[top++]=resume;stack[top++]=iterations;
        pc=address(target);actor=who;resume=iterations=0;
    }
    boolean nested(){return top!=0;}
    private boolean take(){
        if(b==0 || ++iterations<b)return true;
        iterations=0;
        return false;
    }
    private int stop()throws IOException{
        if(resume!=0)address(resume);
        if(top==0)return END;
        iterations=stack[--top];resume=stack[--top];
        actor=stack[--top];pc=stack[--top];
        return MORE;
    }
    int step()throws IOException{
        if(pc==0)return stop();
        at=address(pc++);
        int pos=at*8;
        int op=FieldData.u(bytes,pos);
        a=FieldData.u(bytes,pos+2);b=FieldData.u(bytes,pos+4);c=FieldData.u(bytes,pos+6);
        switch(op){
        case 0:return stop();
        case 1:
            if(automatic && top==0)return MORE;
            resume=pc;return stop();
        case 2:
            if(!take())return MORE;
            if(automatic && top==0){pc=address(a);return MORE;}
            resume=a;return stop();
        case 3:if(take())pc=address(a);return MORE;
        case 4:call(a,b==0?actor:event(b));return MORE;
        case 6:
            if(roll(100)+1>=(dice>=0?(short)a:a)){
                if(b!=0)pc=address(b);
                else if(automatic && top==0)pc=at;
                else{
                    // DOS battle callbacks retry this random instruction
                    // on the next turn, including after a prior branch.
                    if(dice>=0)resume=at;
                    return stop();
                }
            }
            return MORE;
        case 8:resume=address(pc);return MORE;
        case 0xa2:
            FieldData.check(a>0);
            pc=address(pc+roll(a));return MORE;
        default:return op;
        }
    }
    // DOS combat uses a 24-bit game dice stream. Keep unrelated scene
    // scripts and the network implementation independent of combat rolls.
    int dice=-1;
    void seedBattle(){dice=random.nextInt()&0xffffff;}
    static int nextRoll(int state){return (state*0xfd43fd+0xc39ec3)&0xffffff;}
    int draw(){return dice=nextRoll(dice);}
    // A logical DOS animation advances the game stream even when the
    // phone skips a paint. Apply the affine recurrence in O(log frames).
    void skipRolls(int frames){
        int mul=0xfd43fd,add=0xc39ec3,q=dice;
        while(frames>0){
            if((frames&1)!=0)q=mul*q+add;
            add*=mul+1;
            mul*=mul;
            frames>>>=1;
        }
        dice=q&0xffffff;
    }
    int roll(int n){
        if(dice<0)return (random.nextInt()&0x7fffffff)%n;
        int a=draw();
        return n<=128?(a*n)>>>24:(int)(((long)a*n)>>>24);
    }

    // Dispatch families. An opcode reaching a handler does not imply parity
    // with the original engine, or authorize a new playable script root.
    static int kind(int op){
        switch(op){
        case 0x00:case 0x01:case 0x02:case 0x03:case 0x04:case 0x06:case 0x08:
        case 0xa2:
            return FLOW;
        case 0x17:case 0x18:case 0x19:case 0x1a:case 0x1b:case 0x1c:case 0x1d:
        case 0x22:case 0x23:case 0x29:case 0x2b:case 0x2c:case 0x2d:case 0x2f:
        case 0x30:case 0x31:case 0x34:case 0x45:case 0x4a:case 0x55:case 0x56:
        case 0x57:case 0x5a:case 0x5d:case 0x5f:case 0x61:case 0x62:case 0x63:
        case 0x65:case 0x74:case 0x75:case 0x79:case 0x86:case 0x88:case 0x8a:
        case 0x8d:case 0x98:case 0xa1:
            return PARTY;
        case 0x07:case 0x21:case 0x28:case 0x2a:case 0x2e:case 0x33:case 0x39:
        case 0x3a:case 0x42:case 0x5b:case 0x5c:case 0x5e:case 0x60:case 0x64:
        case 0x66:case 0x67:case 0x68:case 0x69:case 0x6a:case 0x6b:case 0x89:
        case 0x91:case 0x92:case 0x9c:case 0x9e:case 0x9f:
            return BATTLE;
        case 0x35:case 0x36:case 0x37:case 0x47:case 0x4f:case 0x50:case 0x51:
        case 0x53:case 0x54:case 0x71:case 0x73:case 0x76:case 0x77:case 0x80:
        case 0x8b:case 0x8c:case 0x8e:case 0x93:case 0x96:case 0x9b:case 0xa3:
        case 0xa4:case 0xa5:case 0xa6:
            return DISPLAY;
        case 0x0a:case 0x26:case 0x27:case 0x4d:case 0x4e:case 0xa0:
            return INTERACTION;
        case 0x78:
            return RESERVED;
        case 0x05:case 0x09:case 0x0b:case 0x0c:case 0x0d:case 0x0e:case 0x0f:
        case 0x10:case 0x11:case 0x12:case 0x13:case 0x14:case 0x15:case 0x16:
        case 0x1e:case 0x1f:case 0x20:case 0x24:case 0x25:case 0x38:case 0x3b:
        case 0x3c:case 0x3d:case 0x3e:case 0x3f:case 0x40:case 0x41:case 0x43:
        case 0x44:case 0x46:case 0x49:case 0x4b:case 0x4c:case 0x52:case 0x58:
        case 0x59:case 0x6c:case 0x6d:case 0x6e:case 0x6f:case 0x70:case 0x7a:
        case 0x7b:case 0x7c:case 0x7d:case 0x7e:case 0x7f:case 0x81:case 0x82:
        case 0x83:case 0x84:case 0x85:case 0x87:case 0x8f:case 0x90:case 0x94:
        case 0x95:case 0x97:case 0x99:case 0x9a:case 0xffff:
            return FIELD;
        default:return UNHANDLED;
        }
    }
}
