package pb;

/** A reusable undo snapshot for an event. A failed script must never commit a
 * partial item transfer, position change, trigger cursor or automatic save. */
final class StoryFrame {
    private final int[] saved;
    private final boolean[] taken;
    private final QuestItems bag=new QuestItems();
    private int part,x,y,dir,track,cash,hero,scene,map,trigger;
    private final int[] roles=new int[Party.SIZE],world;
    StoryFrame(FieldData f){saved=new int[f.limit*11];taken=new boolean[f.limit];world=new int[f.world.length];}
    private void copy(int[] values,int n,boolean restore){
        int count=values.length;
        if(restore)System.arraycopy(saved,n*count,values,0,count);
        else System.arraycopy(values,0,saved,n*count,count);
    }
    void transfer(Story story,boolean restore){
        Journey g=story.game;FieldData f=g.f;
        copy(f.nx,0,restore);copy(f.ny,1,restore);copy(f.state,2,restore);
        copy(f.mode,3,restore);copy(f.changed,4,restore);
        copy(g.face,5,restore);copy(g.autoStep,6,restore);
        copy(f.vanish,7,restore);copy(f.layer,8,restore);
        copy(story.world.auto,9,restore);copy(story.world.wait,10,restore);
        if(restore){
            System.arraycopy(taken,0,f.taken,0,taken.length);
            System.arraycopy(roles,0,story.party.data,0,roles.length);
            System.arraycopy(world,0,f.world,0,world.length);
            story.part=part;g.scene=scene;story.trigger=trigger;
            try{if(g.map.id!=map)g.map.load(map);story.effects.palette();}
            catch(java.io.IOException bad){g.message("Map restore failed");}
        }else{
            System.arraycopy(f.taken,0,taken,0,taken.length);
            part=story.part;scene=g.scene;map=g.map.id;trigger=story.trigger;
            System.arraycopy(story.party.data,0,roles,0,roles.length);
            System.arraycopy(f.world,0,world,0,world.length);
        }
        QuestItems from=restore?bag:story.items,to=restore?story.items:bag;
        to.size=from.size;
        System.arraycopy(from.ids,0,to.ids,0,from.size);
        System.arraycopy(from.counts,0,to.counts,0,from.size);
        if(restore){
            g.x=x;g.y=y;g.dir=dir;g.fieldMusic=track;
            story.cash=cash;story.hero=hero;story.party.align(g);
        }else{
            x=g.x;y=g.y;dir=g.dir;track=g.fieldMusic;
            cash=story.cash;hero=story.hero;
        }
    }
}
