package pb;

/** DOS opening-specific event selection, UI prompts and persistent poses. */
final class InnEpisode implements Episode {
    // Only the tested roots of this DOS edition may make persistent changes.
    // Scripts choose the next entry, even for repeat visits to the same NPC.
    public int checkpoint(int id,int address){
        switch(address){
        case 7952:return id==0?1:0;
        case 4701:return id==57?2:0;
        case 4771:return id==57?3:0;
        case 5020:return id==63?4:0;
        case 4976:return id==20?5:0;
        case 4999:return id==21?6:0;
        case 4885:return id==16?7:0;
        case 5066:return id==63?8:0;
        case 5157:return id==20?9:0;
        case 5944:return id==125?10:0;
        case 5852:return id==124?11:0;
        case 5319:return id==0?12:0;
        case 5442:return id==36?13:0;
        case 5380:return id==37?14:0;
        case 5486:return id==60?15:0;
        case 5881:return id==124?16:0;
        default:return 0;
        }
    }
    private static final int WINE=272;
    public int requiredItem(Story st){return st.part==7?WINE:0;}
    public boolean valid(int part,int hero,QuestItems items){
        return part>=0 && part<=16 && hero==(part==6?208:2) &&
            items.count(WINE)==(part==7?1:0) && (part<15 || items.count(279)==1);
    }
    public boolean blocked(int id,int part){return id==45 && ((part>0 && part<8) || part==14);}
    public boolean passage(Story st,int event){
        if(st.game.scene!=1 || (event!=8 && event!=10))return false;
        int pc=st.f.script(event);
        // The tray and the initial locked hatch have their own DOS responses.
        return event==8 ? pc==4549 || pc==4604 :
            pc==4479 || pc==4510 || pc==4520 || pc==4601;
    }
    // Only side conversations. Never start a later checkpoint out of order.
    public boolean optional(Story st,int event){
        int pc=st.f.script(event);
        switch(event){
        case 83:return pc>=5593 && pc<5639;
        case 84:return pc>=5639 && pc<5679;
        case 85:return pc>=5679 && pc<5719;
        case 113:return pc>=7739 && pc<7763;
        case 129:return pc==8157;
        case 189:return pc==8270 || pc==8324 || pc==8329;
        case 192:return pc==6419 || pc==6434 || pc==6441;
        case 62:case 78:case 86:case 87:case 119:case 128:
        case 130:case 131:case 132:case 133:case 176:case 177:
        case 181:case 200:case 201:
            return pc>=st.f.starts[event] && pc<st.f.starts[event]+60;
        }
        return false;
    }
    public int practice(Story st){
        for(int j=0;j<16;j++){
            int i=151+(j+2)%16;
            if(st.f.visible(i) && encounter(st,i))return i;
        }
        return 0;
    }
    public boolean encounter(Story st,int event){
        // Opt-in encounters in the trial only. Never enter a battle via a
        // preview dialogue or grant combat rewards to a story checkpoint.
        if(st.part!=0 || event<151 || event>166)return false;
        int pc=st.f.script(event);
        return st.f.op(pc)==7 && st.f.arg(pc,1)==40091 && st.f.arg(pc,2)==40089;
    }
    public int keeper(){return 57;}
    public boolean supported(FieldData f){
        if(f.limit<=76 || f.map(1)!=12 || f.map(3)!=10)return false;
        int start=FieldData.u(f.scenes,2);
        return f.op(start)==0x43 && f.op(start+2)==0x46 && f.op(start+3)==0x65 &&
            f.op(f.starts[57])==0x40 && f.portal[4]==3;
    }
    public void entered(Story st){
        Journey game=st.game;FieldData f=st.f;
        if(game.scene==4 && st.part>=12){
            // The town runner has already completed her one-shot path.
            int p=5316;
            f.nx[84]=f.arg(p,0)*32+f.arg(p,2)*16;
            f.ny[84]=f.arg(p,1)*16+f.arg(p,2)*8;
            game.face[84]=0;
        }
        if(st.part>=7 && game.scene==1){
            game.autoStep[17]=1;
            game.face[27]=1;
            f.nx[27]+=16;f.ny[27]+=8;
        }
        if(st.part>=2 && game.scene==3 && st.innX>0){
            f.nx[57]=st.innX;f.ny[57]=st.innY;
            game.autoStep[74]=game.autoStep[75]=1;
        }
    }
    public int goal(Story st){
        Journey game=st.game;int part=st.part,pc=st.pc;
        if(pc!=0 || part==0 || part>=9)return 0;
        if(st.trigger!=0 && (st.trigger!=16 || (game.x>1000 && game.y>800)))return st.trigger;
        if(part>=4){
            if(game.scene==3)return part==6?52:54;
            if(game.scene==1){
                return game.x<1000?19:13;
            }
            return 0;
        }
        if(game.scene==1 && part==1)return 4;
        return 0;
    }
    // The runner walks up before the first page. Both exits are independent
    // of the conversation and can be shown after the event has committed.
    public int motion(Story st,int event,int address){
        if(st.part==11 && st.game.scene==4 && event==84){
            if(address==5302)return APPROACH;
            if(address==5304)return DEPART;
        }
        if(st.part==14 && st.game.scene==3 && event==60 && address==5584)return DEPART;
        return NORMAL;
    }
    public String advice(Story st){
        int scene=st.game.scene;
        switch(st.part){
        case 1:return "走出房門  在樓上找李大娘";
        case 2:return "下樓到客棧大廳找李大娘";
        case 3:return "走到客棧門口  找醉道士說話";
        case 4:case 8:return "去客棧大廳左邊的廚房找李大娘";
        case 5:return "靠近廚房的桌子  按空格端酒菜";
        case 6:return "端酒菜上樓  送到苗人的客房";
        case 7:return "靠近醉道士  按 F 選桂花酒使用";
        case 9:return scene==5?"到碼頭找水生叔問買蝦的事":"出客棧往東去漁港找水生叔";
        case 10:return "在漁港找張四打聽消息";
        case 11:return "從漁港往西走回餘杭鎮";
        case 12:return scene==2?"靠近洪大夫  按空格說話":
                       scene==3?"進李大娘的房間找洪大夫":"回客棧  進大娘的房間找洪大夫";
        case 13:return "在李大娘的房間找王小虎說話";
        case 14:return "回到客棧大廳  往大門走";
        case 15:return "帶著破天鎚回漁港找張四";
        case 16:return "靠近碼頭的小船  按空格出發";
        default:return hint(st);
        }
    }
    public String hint(Story st){
        Journey game=st.game;int part=st.part;
        if(part==1)return game.scene==1?"走出房門":"找李大娘";
        if(part==2)return "下樓找大娘";
        if(part==3)return "找醉道士";
        if(part==4 || part==8)return "廚房找大娘";
        if(part==5)return "端起桌上酒菜";
        if(part==6)return "上樓送酒菜";
        if(part==7)return game.scene==3?"F 給道士酒":"下樓找道士";
        if(part==9){
            if(game.scene==5)return "碼頭找水生叔";
            if(game.scene==4)return "東邊去漁港";
            return "出客棧去漁港";
        }
        if(part==10)return "碼頭找張四";
        if(part==11)return "回餘杭鎮";
        if(part==12 || part==13){
            if(game.scene==2)return part==12?"找洪大夫":"問王小虎";
            return game.scene==3?"進大娘房間":"趕回客棧";
        }
        if(part==14)return "到客棧門口";
        if(part==15)return "碼頭再找張四";
        if(part==16)return "空格 上船";
        return "";
    }
}
