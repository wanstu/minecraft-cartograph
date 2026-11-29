package com.wanstu.cartograph.v4;

import java.util.Objects;
import java.util.function.Function;

/** Bounded owner-confined identity cache. Collisions only reduce hit rate.
 * Use only for immutable keys whose derived value is stable for the owner lifetime. */
public final class IdentityFactCache<K,V>{
    private final Object[] keys,values;
    public IdentityFactCache(int capacity){
        if(capacity<1||capacity>8192||Integer.bitCount(capacity)!=1)throw new IllegalArgumentException("Capacity");
        keys=new Object[capacity];values=new Object[capacity];
    }
    @SuppressWarnings("unchecked")
    public V get(K key,Function<? super K,? extends V> factory){
        Objects.requireNonNull(key);
        int hash=System.identityHashCode(key),slot=(hash^(hash>>>16))&(keys.length-1);
        if(keys[slot]==key)return (V)values[slot];
        V value=Objects.requireNonNull(factory.apply(key));
        keys[slot]=key;values[slot]=value;return value;
    }
}
