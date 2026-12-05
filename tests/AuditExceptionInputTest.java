package fr.bloquepub.app;
public final class AuditExceptionInputTest {
    static int n;
    static void ok(boolean b){n++;if(!b)throw new AssertionError("case "+n);}
    public static void main(String[] args){
        ok(ExceptionInput.validate("")==ExceptionInput.Result.OK);
        ok(ExceptionInput.validate("a.fr, B.FR; c.fr\n") == ExceptionInput.Result.OK);
        ok(ExceptionInput.validate("https://a.fr") == ExceptionInput.Result.INVALID);
        ok(ExceptionInput.validate("a.fr\ninvalid") == ExceptionInput.Result.INVALID);
        ok(ExceptionInput.validate("a.fr ".repeat(1024)) == ExceptionInput.Result.OK);
        ok(ExceptionInput.validate("a.fr ".repeat(1025)) == ExceptionInput.Result.TOO_LARGE);
        ok(ExceptionInput.validate(" ".repeat(32768)) == ExceptionInput.Result.OK);
        ok(ExceptionInput.validate(" ".repeat(32769)) == ExceptionInput.Result.TOO_LARGE);
        ok(ExceptionInput.acceptsEdit(32767,0,1));
        ok(!ExceptionInput.acceptsEdit(32768,0,1));
        ok(ExceptionInput.acceptsEdit(32768,2,2));
        ok(!ExceptionInput.acceptsEdit(32768,1,2));
        ok(ExceptionInput.acceptsEdit(40000,10,0));
        ok(!ExceptionInput.acceptsEdit(40000,0,1));
        ok(!ExceptionInput.acceptsEdit(40000,1,1));
        ok(!ExceptionInput.acceptsEdit(Integer.MAX_VALUE,0,Integer.MAX_VALUE));
        ExceptionInput.Draft draft=new ExceptionInput.Draft("A.FR, b.fr; invalid");
        ok(draft.raw().equals("A.FR, b.fr; invalid"));
        ok(draft.entries.size()==3);
        ok(draft.add("a.fr.")==ExceptionInput.Draft.Add.DUPLICATE);
        ok(draft.add("https://c.fr")==ExceptionInput.Draft.Add.INVALID);
        ok(draft.add("C.FR.")==ExceptionInput.Draft.Add.OK);
        ok(draft.raw().equals("A.FR\nb.fr\ninvalid\nc.fr"));
        ok(ExceptionInput.validate(draft.raw())==ExceptionInput.Result.INVALID);
        draft.remove(2);
        ok(ExceptionInput.validate(draft.raw())==ExceptionInput.Result.OK);
        ok(draft.raw().equals("A.FR\nb.fr\nc.fr"));
        ok(ExceptionInput.Draft.listEligible("invalid "+"a.fr ".repeat(1023)));
        ok(!ExceptionInput.Draft.listEligible("invalid "+"a.fr ".repeat(1024)));
        ok(!ExceptionInput.Draft.listEligible(" ".repeat(32769)));
        ExceptionInput.Draft full=new ExceptionInput.Draft("a.fr ".repeat(1024));
        ok(full.add("b.fr")==ExceptionInput.Draft.Add.TOO_LARGE);
        full.remove(0);ok(full.add("b.fr")==ExceptionInput.Draft.Add.OK);
        ExceptionInput.Draft empty=new ExceptionInput.Draft(" ");
        ok(empty.raw().equals(" "));ok(empty.add("x.fr")==ExceptionInput.Draft.Add.OK);empty.remove(0);ok(empty.raw().isEmpty());
        ExceptionInput.Revision revision=new ExceptionInput.Revision();
        ok(!revision.pending());
        Object initial=revision.current();
        Object first=revision.saved();
        ok(revision.pending());ok(first!=initial);ok(revision.isCurrent(first));
        Object second=revision.saved();
        ok(second!=first);ok(!revision.isCurrent(first));
        revision.published(first);ok(revision.pending());
        revision.published(second);ok(!revision.pending());
        Object third=revision.saved();revision.published(initial);ok(revision.pending());
        revision.published(third);ok(!revision.pending());
        System.out.println("Audit exception input: "+n+" assertions OK");
    }
}
