package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.world.BlockProbe;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/** What one sweep knows about the chunk sections around its current x, so a section without targets costs one question. */
final class FieldSections {
  // A huge configured radius must not allocate by volume.
  private static final int MAX_CACHED_SECTIONS = 1024;

  private final WorldRef world;
  private final @Nullable BlockProbe probe;
  private final AdaptScheduler scheduler;
  private final boolean regionized;
  private final int firstSectionY;
  private final int firstChunkZ;
  private final int chunksZ;
  private final Answer @Nullable [] answers;
  private int chunkX = Integer.MIN_VALUE;

  FieldSections(WorldRef world, @Nullable BlockProbe probe, int lowestY, int highestY, int firstChunkZ, int lastChunkZ) {
    this.world = world;
    this.probe = probe;
    this.firstChunkZ = firstChunkZ;
    scheduler = AdaptApi.scheduler();
    regionized = scheduler.isRegionized();
    firstSectionY = lowestY >> 4;
    chunksZ = lastChunkZ - firstChunkZ + 1;
    long count = (long) chunksZ * Math.max(0, (highestY >> 4) - firstSectionY + 1);
    answers = count <= MAX_CACHED_SECTIONS ? new Answer[(int) count] : null;
  }

  Answer at(int chunkX, int sectionY, int chunkZ) {
    if (answers == null) {
      return ask(chunkX, sectionY, chunkZ);
    }
    if (chunkX != this.chunkX) {
      Arrays.fill(answers, null);
      this.chunkX = chunkX;
    }
    int index = (sectionY - firstSectionY) * chunksZ + chunkZ - firstChunkZ;
    Answer known = answers[index];
    if (known == null) {
      known = ask(chunkX, sectionY, chunkZ);
      answers[index] = known;
    }
    return known;
  }

  /** Live, so it also sees blocks changed since {@link #at} answered. Only for a section answered {@link Answer#TEST}. */
  boolean matches(int x, int y, int z) {
    return probe.matches(x, y, z);
  }

  /** Other plugins ran and may have put a target into a section that had none. */
  void changed() {
    if (probe == null || answers == null) {
      return;
    }
    for (int i = 0; i < answers.length; i++) {
      if (answers[i] == Answer.EMPTY) {
        answers[i] = null;
      }
    }
  }

  private Answer ask(int chunkX, int sectionY, int chunkZ) {
    if ((regionized && !scheduler.owns(world, chunkX, chunkZ)) || !world.isChunkLoaded(chunkX, chunkZ)) {
      return Answer.UNREADABLE;
    }
    if (probe == null) {
      return Answer.READ;
    }
    return probe.sectionMayMatch(chunkX, sectionY, chunkZ) ? Answer.TEST : Answer.EMPTY;
  }

  enum Answer {
    /** This thread does not own the chunk, or it is not loaded. */
    UNREADABLE,
    /** No block matches. */
    EMPTY,
    /** Some block may match. */
    TEST,
    /** The platform cannot tell, so every block is read. */
    READ;

    boolean skipped() {
      return this == UNREADABLE || this == EMPTY;
    }
  }
}
