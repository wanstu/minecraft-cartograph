package com.wanstu.cartograph.v4;
public final class IdentityFactCacheTest{
    public static void main(String[] args){
        var c=new IdentityFactCache<String,String>(1);
        String a=new String("a"),b=new String("a");
        String first=c.get(a,k->new String("first"));
        if(c.get(a,k->{throw new AssertionError("cache miss");})!=first)throw new AssertionError("identity hit");
        if(!c.get(b,k->"second").equals("second"))throw new AssertionError("equals is not identity");
        try{c.get(a,k->{throw new IllegalStateException("factory");});throw new AssertionError("expected exception");}catch(IllegalStateException expected){}
        if(!c.get(b,k->{throw new AssertionError("failed factory changed cache");}).equals("second"))throw new AssertionError("collision recovery");
        if(!c.get(a,k->"third").equals("third"))throw new AssertionError("collision replacement");
        for(int i=0;i<10000;i++){var k=new String("key"+i);if(!c.get(k,String::toString).equals(k))throw new AssertionError("churn");}
        System.out.println("PASS: identity hits, exact collision replacement, failed factory isolation and bounded churn");
    }
}
