package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

/** Sounds and the few particle accents of the statue, played for everyone near it whatever their client draws. */
final class StasisFx {
  private static final Id IRON_PLACE = Id.minecraft("block.iron_trapdoor.close");
  private static final Id IRON_HIT = Id.minecraft("block.metal.hit");
  private static final Id COPPER_HIT = Id.minecraft("block.copper.hit");
  private static final Id SNOW_HIT = Id.minecraft("block.snow.hit");
  private static final Id BONE_HIT = Id.minecraft("block.bone_block.hit");

  private StasisFx() {
  }

  /** Whether the server's effects mode lets the statue use display entities at all. */
  static boolean displaysAllowed() {
    return Engine.bridge().fx().displaysAllowed(FxKind.AESTHETIC);
  }

  static void sound(ContentComponent owner, Loc at, @Nullable PlayerRef cause, Id sound, double volume, double pitch) {
    Fx.now(owner, at, FxPriority.TRANSITION, FxKind.AESTHETIC, cause).sound(sound, (float) volume, (float) pitch);
  }

  static Id place(GolemBody body) {
    return switch (body) {
      case IRON -> IRON_PLACE;
      case COPPER -> Sounds.BLOCK_COPPER_PLACE;
      case FROST -> Sounds.BLOCK_SNOW_PLACE;
      case BONE -> Sounds.BLOCK_BONE_BLOCK_PLACE;
    };
  }

  static Id hit(GolemBody body) {
    return switch (body) {
      case IRON -> IRON_HIT;
      case COPPER -> COPPER_HIT;
      case FROST -> SNOW_HIT;
      case BONE -> BONE_HIT;
    };
  }

  /** Six chips of {@code block} off the statue's faces: an accent on the slam, never the effect itself. */
  static void crack(ContentComponent owner, Loc at, @Nullable PlayerRef cause, Id block) {
    BlockStateRef state = AdaptApi.platform().host().items().blockState(block);
    if (state != null) {
      Fx.now(owner, at, FxPriority.TRANSITION, FxKind.AESTHETIC, cause).particle(Particles.blockCrack(state), 6, 0D, 0.5D, 0D,
          0.35D, 0.05D);
    }
  }

  /** The pickup sound where the owner stands, as the packed item reaches them. */
  static void pickup(ContentComponent owner, PlayerRef player) {
    Loc at = player.isOnline() ? player.location() : null;
    if (at != null) {
      Fx.sound(owner, player, at, Sounds.ENTITY_ITEM_PICKUP, 0.6F, 1.0F, FxKind.FUNCTIONAL);
    }
  }

  /** Runs {@code task} on {@code entity}'s thread: now when this thread owns it, else as soon as it can. */
  static void onEntity(EntityRef entity, Runnable task) {
    if (AdaptApi.scheduler().owns(entity)) {
      task.run();
    } else {
      AdaptApi.scheduler().runEntity(entity, task);
    }
  }

  /** Runs {@code task} on the region of {@code at}: now when this thread owns it, else next tick, else {@code refused}. */
  static void onRegion(Loc at, Runnable task, Runnable refused) {
    if (AdaptApi.scheduler().owns(at)) {
      task.run();
    } else if (!AdaptApi.scheduler().runAt(at, task)) {
      refused.run();
    }
  }
}
