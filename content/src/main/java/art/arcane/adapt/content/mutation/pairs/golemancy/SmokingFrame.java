package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Golemancy leading Stealth, second ability: a golem that takes a heavy hit puffs out a smoke cloud that blinds the
 * mobs around it and hides you when you stand close.
 */
public final class SmokingFrame extends PairAbility<SmokingFrame.Config> {
  private static final Rgb FRAME_SMOKE = new Rgb(92, 88, 84);
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private final Golems.Cooldowns golems = new Golems.Cooldowns();

  public SmokingFrame(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("campfire"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().cloudMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    golems.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Golems.Hit hit = Golems.struck(e);
    if (hit == null || getActiveLevel(hit.owner()) <= 0 || !golems.ready(hit.golem().id(), System.currentTimeMillis())) {
      return;
    }
    MobRef golem = hit.body();
    if (e.finalDamage() < Math.max(getConfig().heavyHitMinimum, golem.maxHealth() * getConfig().heavyHitShare)) {
      return;
    }
    fire(hit.owner(), hit.other(), golem.location(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    Golems.Hit hit = context(Golems.Hit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    MobRef golem = hit.body();
    golems.start(hit.golem().id(), System.currentTimeMillis(), byLevel(getConfig().golemCooldownMillisByLevel, use.level()));
    int ticks = (int) Math.max(1L, byLevel(getConfig().cloudMillisByLevel, use.level()) / 50L);
    double r = getConfig().cloudRadius;
    int blinded = 0;
    for (EntityRef near : golem.nearbyEntities(r, r, r)) {
      if (blinded >= getConfig().maxBlinded) {
        break;
      }
      if (near instanceof LivingRef mob && !(near instanceof PlayerRef) && mob.tameOwner() == null && Golems.of(mob).isEmpty()
          && canPVE(owner, mob)) {
        AdaptApi.scheduler().runEntity(mob, () -> mob.addEffect(EffectInstance.of(BLINDNESS, ticks, 0)));
        blinded++;
      }
    }
    if (!hit.other().isDead() && !(hit.other() instanceof PlayerRef) && blinded < getConfig().maxBlinded) {
      LivingRef attacker = hit.other();
      AdaptApi.scheduler().runEntity(attacker, () -> attacker.addEffect(EffectInstance.of(BLINDNESS, ticks, 0)));
    }
    Loc at = golem.location();
    if (owner.location().sameWorld(at) && owner.location().distanceSquared(at) <= r * r) {
      AdaptApi.scheduler().runEntity(owner, () -> owner.addEffect(EffectInstance.of(INVISIBILITY, ticks, 0)));
    }
    if (StealthFx.openSmoke(this, at.add(0D, 1D, 0D), FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, r)
        .shape(FieldSpec.Shape.SPHERE, r).blocksSight().lifetimeTicks(ticks).owner(owner), r, ticks,
        StealthFx.smokeTint(FRAME_SMOKE), owner).isEmpty()) {
      fx(at.add(0, 1, 0), FxPriority.COMBAT, FxKind.AESTHETIC, owner).burst(Particles.CAMPFIRE_COSY_SMOKE, 20, r * 0.5D);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A golem that takes a heavy hit puffs out a smoke cloud that blinds its attackers and hides you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the cloud blinds and hides at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the cover up longer.")
    long[] cloudMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Time each golem waits between two clouds at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let golems smoke more often.")
    long[] golemCooldownMillisByLevel = {40_000L, 30_000L, 20_000L};
    @ConfigDoc(value = "Share of the golem's maximum health one hit must take to count as heavy.", impact = "Lower values let lighter hits make smoke.")
    double heavyHitShare = 0.1D;
    @ConfigDoc(value = "Smallest hit that counts as heavy, in health.", impact = "Lower values let lighter hits make smoke.")
    double heavyHitMinimum = 4D;
    @ConfigDoc(value = "Blocks around the golem the cloud covers.", impact = "Higher values blind and hide over a wider area.")
    double cloudRadius = 3D;
    @ConfigDoc(value = "Most mobs one cloud blinds.", impact = "Higher values blind bigger crowds.")
    int maxBlinded = 8;
  }
}
