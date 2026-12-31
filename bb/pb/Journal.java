package pb;

import java.io.*;


/** Versioned journey payload. Keep this schema independent of the application version. */
final class Journal {
    private static final int PREVIOUS=0x50424632,THIRD=0x50424633,MAGIC=0x50424634,FIFTH=0x50424635;
    static final int AUTO=4;
    final boolean recovered;
    private byte[] animation;
    final int hero;
    final QuestItems items=new QuestItems();
    final int scene,x,y,dir,preset;
    final int[] changed,state,mode;
    private final int[] roles,world,layer,vanish;
    final int cash,part,innX,innY,track;
    final boolean[] taken;
    // The slot menu displays only a summary. Retaining all four decoded
    // worlds here would pin the previous saves throughout the next battle.
    static final class Summary {
        final int scene,x,y,count;
        final boolean recovered;
        Summary(Journal j){
            scene=j.scene;x=j.x;y=j.y;recovered=j.recovered;
            int n=0;
            for(int i=0;i<j.items.size;i++)n+=j.items.counts[i];
            for(int i=1;i<j.taken.length;i++)if(j.taken[i])n++;
            count=n;
        }
    }
    static Journal read(int slot,Journey game)throws Exception{
        Exception problem=null;
        for(int n=0;n<2;n++){
            try{
                byte[] buf=SaveStore.read(game.f.savePrefix,slot,n!=0);
                if(buf!=null)return new Journal(buf,game,n!=0);
            }catch(Exception e){problem=e;}
        }
        if(problem!=null)throw problem;
        throw new IOException("Empty slot");
    }
    Journal(byte[] buf,Journey game,boolean backup)throws Exception{
        FieldData data=game.f;recovered=backup;
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(buf));
        int version=in.readInt();
        if((version!=FIFTH && version!=MAGIC && version!=THIRD && version!=PREVIOUS)||in.readUnsignedShort()!=data.legacyLimit)
            throw new IOException("Other save version");
        scene=in.readUnsignedShort();x=in.readUnsignedShort();y=in.readUnsignedShort();
        dir=in.readUnsignedByte();preset=in.readUnsignedByte();
        FieldData.check(scene>0&&scene<=data.worldScenes&&x<2048&&y<2048&&dir<4&&preset<Journey.STOPS.length);
        part=in.readUnsignedByte();cash=in.readInt();track=in.readUnsignedShort();
        innX=in.readUnsignedShort();innY=in.readUnsignedShort();
        FieldData.check((version!=PREVIOUS || part<=4) && cash>=0 && cash<=999999 && track<1024 && innX<2048 && innY<2048);
        state=new int[data.limit];mode=new int[data.limit];
        changed=new int[data.limit];taken=new boolean[data.limit];
        for(int i=1;i<data.legacyLimit;i++){
            state[i]=in.readShort();mode[i]=in.readUnsignedShort();
            changed[i]=in.readUnsignedShort();taken[i]=in.readBoolean();
            if(changed[i]==65535 && version>=MAGIC)changed[i]=-1;
            FieldData.check((changed[i]<=0 || data.op(changed[i])>=0) && (!taken[i] || data.loot[i]>0));
        }
        hero=version==PREVIOUS?2:in.readUnsignedShort();
        if(version!=PREVIOUS)items.read(in);
        layer=new int[data.limit];vanish=new int[data.limit];
        for(int i=1;i<data.limit;i++){
            layer[i]=(short)FieldData.u(data.objects,(i-1)*32+6);
            if(i<data.legacyLimit)continue;
            state[i]=(short)FieldData.u(data.objects,(i-1)*32+12);
            mode[i]=FieldData.u(data.objects,(i-1)*32+14);
        }
        if(version>=MAGIC){
            roles=new int[Party.SIZE];world=new int[data.world.length];
            readValues(in,roles);readValues(in,world);
            for(int i=Party.SECONDARY;i<Party.DICE;i++)
                FieldData.check(roles[i]>=0 && roles[i]<=(i<Party.PRACTICE?99:65535));
            FieldData.check(roles[Party.DICE]>=0 && roles[Party.DICE]<=0x1000000);
            FieldData.check(roles[Party.COUNT]>=1 && roles[Party.COUNT]<=3);
            for(int i=0;i<3;i++){
                int r=roles[Party.MEMBERS+i];FieldData.check(r>=0 && r<6);
            }
            FieldData.check(roles[12+roles[Party.MEMBERS]]==hero);
            int pat=roles[Party.PALETTE];
            FieldData.check(pat>=0 && pat<game.files.parts[Banks.PAT].length && game.files.parts[Banks.PAT][pat]!=null);
            for(int n=0;n<world.length;n++)if(world[n]!=0){
                int val=world[n]-1;
                if(n>=data.deferred){
                    int op=data.op(val);
                    FieldData.check((op==0x13 || op==0x16 || op==0x24) &&
                        data.arg(val,0)>0 && data.arg(val,0)<data.limit);
                }else if(n<3*(data.worldScenes+1) && n%3==0)
                    FieldData.check(val>0 && val<game.files.maps.maps.length && game.files.maps.maps[val]!=null);
                else FieldData.check(val==0 || data.op(val)>=0);
            }
            int last=0;
            for(;;){
                int i=in.readUnsignedShort();if(i==0)break;
                FieldData.check(i>last && i<data.limit);last=i;
                layer[i]=in.readShort();vanish[i]=in.readInt();
                if(i<data.legacyLimit)continue;
                state[i]=in.readShort();mode[i]=in.readUnsignedShort();
                changed[i]=in.readUnsignedShort();taken[i]=in.readBoolean();
                if(changed[i]==65535)changed[i]=-1;
                FieldData.check((changed[i]<=0 || data.op(changed[i])>=0) && (!taken[i] || data.loot[i]>0));
            }
        }else{roles=null;world=null;}
        if(version==FIFTH){
            FieldData.check(part==Campaign.ARRIVAL && hero<game.files.parts[Banks.MGO].length);
            animation=new byte[in.available()];in.readFully(animation);
            motion(game,false);
        }else FieldData.check(game.story.episode.valid(part,hero,items));
        if(in.available()!=0)throw new IOException("Save size");
    }
    // Increasing indices let us reject duplicate keys and truncated records.
    private static void readValues(DataInputStream in,int[] values)throws IOException{
        int prev=-1;
        for(;;){
            int n=in.readUnsignedShort();if(n==65535)return;
            FieldData.check(n>prev && n<values.length);prev=n;
            values[n]=in.readInt();
        }
    }
    private static void writeValues(DataOutputStream out,int[] values)throws IOException{
        for(int n=0;n<values.length;n++)if(values[n]!=0){
            out.writeShort(n);out.writeInt(values[n]);
        }
        out.writeShort(65535);
    }
    // Only retain differences from the original DOS event positions and
    // automatic script pointers. Verify the complete stream before installing.
    private void motion(Journey g,boolean apply)throws IOException{
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(animation));
        Campaign w=g.story.world;FieldData f=g.f;
        if(apply)w.init();
        int prior=0;
        for(;;){
            int i=in.readUnsignedShort();if(i==0)break;
            FieldData.check(i>prior && i<f.limit);prior=i;
            int mask=in.readUnsignedByte();
            FieldData.check(mask>0 && mask<16);
            if((mask&1)!=0){
                int xx=in.readUnsignedShort(),yy=in.readUnsignedShort();
                FieldData.check(xx<2048 && yy<2048);
                if(apply){f.nx[i]=xx;f.ny[i]=yy;}
            }
            if((mask&2)!=0){
                int d=in.readUnsignedShort(),frame=in.readUnsignedShort();
                if(apply){g.face[i]=d;g.autoStep[i]=frame;}
            }
            if((mask&4)!=0){
                int pc=in.readUnsignedShort();FieldData.check(pc==0 || f.op(pc)>=0);
                if(apply)w.auto[i]=pc;
            }
            if((mask&8)!=0){
                int delay=in.readShort();if(apply)w.wait[i]=delay;
            }
        }
        FieldData.check(in.available()==0);
    }
    private static void writeMotion(Journey g,DataOutputStream out)throws IOException{
        Campaign w=g.story.world;FieldData f=g.f;
        for(int i=1;i<f.limit;i++){
            int pos=(i-1)*32;
            int flags=(f.nx[i]!=FieldData.u(f.objects,pos+2) || f.ny[i]!=FieldData.u(f.objects,pos+4))?1:0;
            if(g.face[i]!=(f.obj(i,10)&3) || g.autoStep[i]!=f.obj(i,11))flags|=2;
            if(w.auto[i]!=f.obj(i,5))flags|=4;
            if(w.wait[i]!=0)flags|=8;
            if(flags==0)continue;
            out.writeShort(i);out.writeByte(flags);
            if((flags&1)!=0){out.writeShort(f.nx[i]);out.writeShort(f.ny[i]);}
            if((flags&2)!=0){out.writeShort(g.face[i]);out.writeShort(g.autoStep[i]);}
            if((flags&4)!=0)out.writeShort(w.auto[i]);
            if((flags&8)!=0)out.writeShort(w.wait[i]);
        }
        out.writeShort(0);
    }
    void restore(Journey j)throws IOException{
        if(animation!=null)motion(j,true);
        j.story.hero=hero;j.story.items=items;
        j.story.part=part;j.story.cash=cash;j.story.innX=innX;j.story.innY=innY;
        if(roles!=null){
            System.arraycopy(roles,0,j.story.party.data,0,roles.length);
            j.story.party.data[Party.DICE]=0;
            if(roles[Party.DICE]!=0)j.story.battle.ai.dice=roles[Party.DICE]-1;
            j.story.battle.growth.prepare(j.story.battle.ai);
            System.arraycopy(world,0,j.f.world,0,world.length);
        }else j.story.party.data[12+j.story.party.leader()]=hero;
        System.arraycopy(layer,0,j.f.layer,0,layer.length);
        System.arraycopy(vanish,0,j.f.vanish,0,vanish.length);
        System.arraycopy(state,0,j.f.state,0,state.length);
        System.arraycopy(mode,0,j.f.mode,0,mode.length);
    }
    static void write(int slot,Journey play)throws Exception{
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        DataOutputStream out=new DataOutputStream(buf);
        FieldData data=play.f;
        out.writeInt(play.story.world.live()?FIFTH:MAGIC);out.writeShort(data.legacyLimit);out.writeShort(play.scene);
        out.writeShort(play.x);out.writeShort(play.y);out.writeByte(play.dir);out.writeByte(play.preset);
        out.writeByte(play.story.part);out.writeInt(play.story.cash);out.writeShort(play.fieldMusic);
        out.writeShort(play.story.innX);out.writeShort(play.story.innY);
        for(int i=1;i<data.legacyLimit;i++){
            out.writeShort(data.state[i]);out.writeShort(data.mode[i]);
            out.writeShort(data.changed[i]);out.writeBoolean(data.taken[i]);
        }
        out.writeShort(play.story.hero);play.story.items.write(out);
        // Zero denotes a pre-0.8.0 save. A literal RNG state of zero is valid.
        int[] party=play.story.party.data;
        party[Party.DICE]=play.story.battle.ai.dice+1;
        try{writeValues(out,party);}finally{party[Party.DICE]=0;}
        writeValues(out,data.world);
        for(int i=1;i<data.limit;i++){
            int base=(i-1)*32;
            if(data.layer[i]==(short)FieldData.u(data.objects,base+6) && data.vanish[i]==0 &&
                (i<data.legacyLimit || (data.changed[i]==0 && !data.taken[i] &&
                data.state[i]==(short)FieldData.u(data.objects,base+12) &&
                data.mode[i]==FieldData.u(data.objects,base+14))))continue;
            out.writeShort(i);out.writeShort(data.layer[i]);out.writeInt(data.vanish[i]);
            if(i<data.legacyLimit)continue;
            out.writeShort(data.state[i]);out.writeShort(data.mode[i]);
            out.writeShort(data.changed[i]);out.writeBoolean(data.taken[i]);
        }
        out.writeShort(0);
        if(play.story.world.live())writeMotion(play,out);
        FieldData.check(buf.size()<=SaveStore.MAX-4);
        out.flush();byte[] bytes=buf.toByteArray();
        // Never replace a usable backup with a corrupt or incompatible record.
        new Journal(bytes,play,false);
        byte[] previous=null;
        try{
            previous=SaveStore.read(data.savePrefix,slot,false);
            if(previous!=null)new Journal(previous,play,false);
        }catch(IOException damaged){previous=null;}
        if(previous!=null)SaveStore.put(data.savePrefix,slot,previous,true);
        else{
            byte[] copy=null;
            try{copy=SaveStore.read(data.savePrefix,slot,true);}catch(IOException damaged){}
            if(copy==null)SaveStore.put(data.savePrefix,slot,bytes,true);
        }
        SaveStore.put(data.savePrefix,slot,bytes,false);
    }
}
