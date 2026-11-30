package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ArmorStandStyle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Agility leading Stealth, third ability: a roll leaves a decoy where you hit the ground, and you roll on unseen while
 * the mobs hunting you go for the copy.
 */
public final class TuckAndVanish extends PairAbility<TuckAndVanish.Config> {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private final AgilityMoves.RollSpotter rolls = new AgilityMoves.RollSpotter();

  public TuckAndVanish(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_helmet"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().unseenTicksByLevel, level) * 50L, 1), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      rolls.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && rolls.rolled(e) >= 0D) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) byLevel(getConfig().unseenTicksByLevel, use.level());
    EntityRef decoy = player.world().spawnArmorStand(player.location(), ArmorStandStyle.bare(),
        (EntityRef stand) -> stand.setCustomName(player.name(), false));
    double radius = getConfig().hunterRadius;
    for (EntityRef nearby : player.nearbyEntities(radius, radius, radius)) {
      if (nearby instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid())) {
        mob.setTarget(decoy instanceof LivingRef living ? living : null);
      }
    }
    player.addEffect(EffectInstance.of(INVISIBILITY, ticks, 0).withParticles(false));
    AdaptApi.scheduler().runEntity(decoy, decoy::remove, ticks);
    fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .burst(Particles.SMOKE, 10, 0.4D)
        .sound(Sounds.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.6F, 1.2F);
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("A roll leaves a decoy behind and hides you while hunters go for it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks you stay unseen and the decoy stands, at levels 1, 2 and 3.", impact = "Higher values give you longer to slip away.")
    long[] unseenTicksByLevel = {20L, 30L, 40L};
    @ConfigDoc(value = "Radius in which hunters are drawn to the decoy, in blocks.", impact = "Higher values fool more of them.")
    double hunterRadius = 16D;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 24_000L, 18_000L};
    }
  }
}
