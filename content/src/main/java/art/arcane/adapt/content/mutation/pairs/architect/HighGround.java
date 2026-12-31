package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Architect leading Swords, second ability: from a pillar you sneak-placed, your sword hits on mobs below you land as
 * falling Crimson Cyclone swings, hitting harder and cutting the mobs around the target.
 */
public final class HighGround extends PairAbility<HighGround.Config> {
  private final PlacedBlocks pillar = new PlacedBlocks(256);

  public HighGround(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if ((!BindingRoute.vanilla(e.player(), ArchitectDeclarations.BIND_SNEAK_PLACE) ? BindingRoute.down(e.player(), ArchitectDeclarations.BIND_SNEAK_PLACE) : e.player().isSneaking()) && getActiveLevel(e.player()) > 0) {
      pillar.record(e.player(), e.block());
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    pillar.forget(e.player().uuid());
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing() || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || !ItemKinds.isSword(player.inventory().mainHand())
        || getActiveLevel(player) <= 0 || target.location().y() > player.location().y() - getConfig().heightAbove) {
      return;
    }
    if (pillar.placedBy(Footing.under(player), player.uuid())) {
      fire(player, target, target.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || use.target() == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double bonus = byLevel(getConfig().bonusByLevel, use.level());
    e.setDamage(e.damage() * (1D + bonus));
    double sweep = e.damage() * getConfig().sweepShare;
    double radius = getConfig().sweepRadius;
    for (EntityRef entity : use.target().nearbyEntities(radius, 1.5D, radius)) {
      if (entity instanceof LivingRef mob && mob.has(EntityTrait.ENEMY) && !mob.uuid().equals(use.target().uuid())
          && canDamageTarget(player, mob)) {
        AdaptApi.scheduler().runEntity(mob, () -> AbilityDamage.deal(mob, sweep, player));
      }
    }
    cue(use.target().location().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.CYCLONE_ARC), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          Looks.waveRig(this, use.target().location(), 0.4D, radius, 8, new Rgb(236, 236, 236), FxKind.AESTHETIC, player);
          fallback.sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.8F, 0.7F);
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sword hits from your own pillar on mobs below land as falling cyclone swings.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share added to a hit from your pillar at levels 1, 2 and 3.", impact = "Higher values hit harder from above.")
    double[] bonusByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "How far below you the target must be, in blocks.", impact = "Higher values need a taller pillar.")
    double heightAbove = 2D;
    @ConfigDoc(value = "Share of the hit dealt to each mob around the target.", impact = "Higher values cut the crowd harder.")
    double sweepShare = 0.4D;
    @ConfigDoc(value = "Blocks around the target the swing cuts.", impact = "Higher values cut a wider circle.")
    double sweepRadius = 2.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
