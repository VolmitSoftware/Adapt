package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Swords, third ability: iron bars you placed cut any hostile pushed or walking into them, with a
 * short bleed, once per mob every few seconds.
 */
public final class IronBarPikes extends PairAbility<IronBarPikes.Config> {
  private static final Id IRON_BARS = Id.minecraft("iron_bars");
  private final PlacedBlocks bars = new PlacedBlocks(256);
  private final Map<UUID, Long> cutAt = new ConcurrentHashMap<>();

  public IronBarPikes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_bars"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (IRON_BARS.equals(e.block().type()) && getActiveLevel(e.player()) > 0) {
      bars.record(e.player(), e.block());
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    bars.forget(e.player().uuid());
  }

  @Override
  public void onTick() {
    if (bars.isEmpty()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && getActiveLevel(player) > 0) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    long now = System.currentTimeMillis();
    double damage = byLevel(getConfig().damageByLevel, use.level());
    int cut = 0;
    int checked = 0;
    for (BlockRef bar : bars.recent(owner.uuid(), Long.MAX_VALUE)) {
      if (checked++ >= getConfig().maxBarsChecked) {
        break;
      }
      Box touch = Box.around(bar.center().position(), 0.75D, 1D, 0.75D);
      for (EntityRef entity : bar.world().entitiesIn(touch, (EntityRef candidate) -> candidate.has(EntityTrait.ENEMY))) {
        if (!(entity instanceof LivingRef mob) || mob.isDead() || !canDamageTarget(owner, mob)) {
          continue;
        }
        Long last = cutAt.get(mob.uuid());
        if (last != null && now - last < getConfig().perMobMillis) {
          continue;
        }
        cutAt.put(mob.uuid(), now);
        AdaptApi.scheduler().runEntity(mob, () -> AbilityDamage.repeat(mob, damage, owner));
        Bleeds.start(this, owner, mob, getConfig().bleedMillis, getConfig().bleedPerProc);
        cue(bar.center(), FxCue.of(ArchitectDeclarations.Cues.BAR_RING), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
            (FxEmitter fallback) -> {
            });
        cut++;
      }
    }
    if (cutAt.size() > 512) {
      cutAt.values().removeIf((Long at) -> now - at > getConfig().perMobMillis);
    }
    return cut > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Iron bars you placed cut and bleed the hostiles that touch them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage a cut deals at levels 1, 2 and 3.", impact = "Higher values make the bars deadlier.")
    double[] damageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "How long the bleed after a cut lasts, in milliseconds.", impact = "Higher values bleed longer.")
    long bleedMillis = 2_000L;
    @ConfigDoc(value = "Damage each half second of bleeding.", impact = "Higher values make bleeds hurt more.")
    double bleedPerProc = 0.5D;
    @ConfigDoc(value = "Time before the same mob can be cut again, in milliseconds.", impact = "Lower values cut more often.")
    long perMobMillis = 3_000L;
    @ConfigDoc(value = "Most of your newest bars checked each round.", impact = "Higher values cover longer fences at more cost.")
    int maxBarsChecked = 64;
  }
}
