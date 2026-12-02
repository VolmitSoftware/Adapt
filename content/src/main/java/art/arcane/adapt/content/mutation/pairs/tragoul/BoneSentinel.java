package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.ServantRise;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.minion.ServantOrder;
import art.arcane.adapt.content.minion.ServantPack;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;

/**
 * TragOul leading Architect, third ability: a servant raised while you stand on a block you placed becomes a sentinel.
 * It rises again in place with a longer lifetime and holds that spot as a guard instead of following you; a servant
 * that never expires keeps its body and only takes the guard order.
 */
public final class BoneSentinel extends ServantRaiseAbility<BoneSentinel.Config> {
  private final Map<UUID, Deque<MobRef>> sentinels = playerState();

  public BoneSentinel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_bars"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lifetimeFactorByLevel, level), 1) + "x", 1);
    statLore(v, byLevel(getConfig().sentinelsByLevel, level), 2);
  }

  @Override
  protected boolean ready(PlayerRef player) {
    return Mutations.farmed(player.world().blockAt(player.location()).relative(0, -1, 0));
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef servant = context(MobRef.class);
    TragoulSkeletalServant pack = ServantRaises.pack();
    if (servant == null || pack == null || !servant.isValid()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long expiresAt = pack.expiresAt(servant);
    if (expiresAt != ServantPack.NEVER_EXPIRES && expiresAt <= 0L) {
      return Outcome.MISSED;
    }
    Loc anchor = servant.location();
    MobRef sentinel = expiresAt == ServantPack.NEVER_EXPIRES ? servant
        : outlast(player, servant, anchor, expiresAt, use.level());
    if (sentinel == null) {
      return Outcome.MISSED;
    }
    pack.order(sentinel, ServantOrder.hold(anchor));
    Deque<MobRef> posted = sentinels.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayDeque<>());
    synchronized (posted) {
      posted.removeIf((MobRef old) -> !old.isValid() || old.isDead());
      posted.addLast(sentinel);
      while (posted.size() > byLevel(getConfig().sentinelsByLevel, use.level())) {
        MobRef relieved = posted.removeFirst();
        pack.order(relieved, ServantOrder.follow());
        unpost(relieved);
      }
    }
    ServantRise.mark(sentinel, player.uuid(), ServantRise.BADGE_TOWER);
    long expires = pack.expiresAt(sentinel);
    int postTicks = expires == ServantPack.NEVER_EXPIRES ? 0
        : (int) Math.min(Integer.MAX_VALUE, Math.max(20L, (expires - System.currentTimeMillis()) / 50L));
    if (!TragoulCues.anchor(TragOulDeclarations.ANCHOR_SENTINEL, sentinel.uuid().toString(), anchor,
        FxCue.of(TragOulDeclarations.CUE_SENTINEL_POST), postTicks)) {
      fx(anchor.add(0, 1D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
          .ring(Particles.WHITE_ASH, 1D, 12, 0.1D);
    }
    fx(anchor.add(0, 1D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .sound(Sounds.BLOCK_BONE_BLOCK_PLACE, 0.8F, 0.7F);
    return Outcome.INSTANT;
  }

  private static void unpost(MobRef relieved) {
    AnchorPort anchors = AnchorPort.current();
    if (anchors.available()) {
      anchors.find(TragOulDeclarations.ANCHOR_SENTINEL, relieved.uuid().toString()).ifPresent(Anchor::remove);
    }
  }

  /** Raises the sentinel again in place with the longer lifetime and retires {@code servant}, or null when it fails. */
  private @Nullable MobRef outlast(PlayerRef player, MobRef servant, Loc anchor, long expiresAt, int level) {
    TragoulSkeletalServant pack = ServantRaises.pack();
    long remainingTicks = Math.max(20L, (expiresAt - System.currentTimeMillis()) / 50L);
    int ticks = (int) Math.min(Integer.MAX_VALUE,
        Math.round(remainingTicks * byLevel(getConfig().lifetimeFactorByLevel, level)));
    MobRef sentinel = pack.raise(player, anchor, ServantRaises.servantLevel(player), ticks);
    if (sentinel == null) {
      return null;
    }
    pack.surrender(servant);
    servant.remove();
    return sentinel;
  }

  @ConfigDescription("A servant raised on your own build rises again as a longer lived sentinel that guards that spot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Lifetime of a sentinel as a multiple of a servant's, at levels 1, 2 and 3; Skeletal Servant's lifetime ceiling still caps it.", impact = "Higher values keep sentinels on guard longer.")
    double[] lifetimeFactorByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Most sentinels at a time at levels 1, 2 and 3; the oldest goes back to following you.", impact = "Higher values guard more spots at once.")
    int[] sentinelsByLevel = {1, 1, 2};
  }
}
