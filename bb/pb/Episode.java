package pb;

/** The edition authorizes script roots, maps them to compatible checkpoints and
 * supplies hints. Execution and scheduling belong to the VM and its host. */
interface Episode {
    boolean supported(FieldData f);
    int checkpoint(int event,int address);
    int requiredItem(Story st);
    boolean valid(int part,int hero,QuestItems items);
    boolean blocked(int id,int part);
    boolean passage(Story st,int event);
    boolean optional(Story st,int event);
    int practice(Story st);
    boolean encounter(Story st,int event);
    int keeper();
    void entered(Story st);
    int goal(Story st);
    String hint(Story st);
    String advice(Story st);
    int NORMAL=0,APPROACH=1,DEPART=2;
    int motion(Story st,int event,int address);
}
