package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.agility.AgilityKip;
import art.arcane.adapt.content.adaptation.agility.AgilityKipUp;
import art.arcane.adapt.content.adaptation.agility.AgilityWindUp;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBloodPact;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * TragOul leading Agility, first ability: a hit heavy enough to set off Blood Pact fills your Wind Up speed and
 * Armor-Up armor at once, and for a few seconds Kip-Up pushes you on with every jump. Each part needs its parent.
 */
public final class FlightResponse extends PairAbility<FlightResponse.Config> {
  private static final String SPEED_SLOT = "speed";
  private static final String ARMOR_SLOT = "armor";
  private final Map<UUID, Long> kipUntil = playerState();
  private final Map<UUID, Boolean> grounded = playerState();

  public FlightResponse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
    needs(PlatformNeed.attribute(Attributes.MOVEMENT_SPEED), PlatformNeed.attribute(Attributes.ARMOR));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fillByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().kipTicksByLevel, level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !TragoulBloodPact.isTriggeringDamage(e.finalDamage(), getConfig().minDamage)
        || ThornsHits.level(player, TragoulBloodPact.ID) <= 0) {
      return;
    }
    fire(player, null, null, false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    if (kipUntil.isEmpty() || !kipUntil.containsKey(id)) {
      return;
    }
    boolean now = player.isOnGround();
    Boolean before = grounded.put(id, now);
    Long until = kipUntil.get(id);
    if (until == null || until < System.currentTimeMillis()) {
      kipUntil.remove(id);
      grounded.remove(id);
      return;
    }
    if (before == null || !before || now || player.velocity().y() <= getConfig().jumpVelocity
        || !AgilityKip.eligible(player)) {
      return;
    }
    Vec3 direction = AgilityKip.intendedDirection(player, e);
    if (direction != null) {
      AgilityKip.push(this, player, direction, getConfig().kipSpeed);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    double fill = byLevel(getConfig().fillByLevel, level);
    int boost = getConfig().boostTicks;
    boolean landed = false;
    AdaptAttributeService attributes = AdaptAttributeService.get();
    if (ThornsHits.level(player, AgilityWindUp.ID) > 0) {
      attributes.applyTimed(player, getId().toString(), SPEED_SLOT, Attributes.MOVEMENT_SPEED,
          getConfig().fullSpeed * fill, AttributeOperation.ADD_MULTIPLIED_TOTAL, boost);
      landed = true;
    }
    if (ThornsHits.level(player, AgilityArmorUp.ID) > 0) {
      attributes.applyTimed(player, getId().toString(), ARMOR_SLOT, Attributes.ARMOR, getConfig().fullArmor * fill,
          AttributeOperation.ADD_VALUE, boost);
      landed = true;
    }
    int kip = byLevel(getConfig().kipTicksByLevel, level);
    if (ThornsHits.level(player, AgilityKipUp.ID) > 0 && kip > 0) {
      kipUntil.put(player.uuid(), System.currentTimeMillis() + (kip * 50L));
      grounded.put(player.uuid(), player.isOnGround());
      landed = true;
    }
    if (!landed) {
      return Outcome.MISSED;
    }
    fx(player.location().add(0, 0.2D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.CLOUD, 8, 0.4D);
    return Outcome.lasting(player, Math.max(kip, 20));
  }

  @ConfigDescription("A heavy hit fills Wind Up speed and Armor-Up armor and lets Kip-Up work on every jump for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How full Wind Up speed and Armor-Up armor are set, at levels 1, 2 and 3.", impact = "Higher values give more speed and armor after a heavy hit.")
    double[] fillByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How long Kip-Up works on every jump, in ticks, at levels 1, 2 and 3.", impact = "Higher values keep the jumps pushing longer.")
    int[] kipTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Damage, after armor, a hit must deal; matches Blood Pact's 2 hearts.", impact = "Lower values let lighter hits set it off.")
    double minDamage = 4D;
    @ConfigDoc(value = "Speed bonus of a full Wind Up, as a multiplier of your speed.", impact = "Higher values make the escape faster.")
    double fullSpeed = 0.3D;
    @ConfigDoc(value = "Armor of a full Armor-Up.", impact = "Higher values make the hit-back armor thicker.")
    double fullArmor = 7.5D;
    @ConfigDoc(value = "How long the speed and armor last, in ticks.", impact = "Higher values keep the boost longer.")
    int boostTicks = 100;
    @ConfigDoc(value = "Lowest upward speed that counts as a jump.", impact = "Higher values need a stronger jump.")
    double jumpVelocity = 0.2D;
    @ConfigDoc(value = "Horizontal speed of each Kip-Up push.", impact = "Higher values push you further with each jump.")
    double kipSpeed = 0.6D;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
