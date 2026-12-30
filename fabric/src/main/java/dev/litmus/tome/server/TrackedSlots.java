package dev.litmus.tome.server;

import java.util.*;
import net.minecraft.core.NonNullList;

public final class TrackedSlots<E> extends NonNullList<E> {
  private final long[] generations;

  public TrackedSlots(int size, E empty) {
    super(new ArrayList<>(Collections.nCopies(size, empty)), empty);
    generations = new long[size];
  }

  public E set(int index, E value) {
    generations[index]++;
    return super.set(index, value);
  }

  public long generation(int index) {
    return generations[index];
  }
}
