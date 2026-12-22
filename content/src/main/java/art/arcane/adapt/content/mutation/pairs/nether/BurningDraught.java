package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * Nether leading Brewing, third ability: drinking a potion within a few seconds of a fight sends a ring of fire out
 * from you. Hostile creatures around you take damage, are thrown back and sear for a moment; players in the ring are
 * only thrown back where you may fight them. Drinking with no fight about does nothing.
 */
public final class BurningDraught extends PairAbility<BurningDraught.Config> {
  private static final Id POTION = Id.minecraft("potion");

  public BurningDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    ItemRef drink = e.item();
    if (e.isCancelled() || !POTION.equals(drink.type()) || Brews.effects(drink).isEmpty() || getActiveLevel(player) <= 0
        || !CombatTag.inCombat(player, getConfig().combatWindowMillis)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    double radius = byLevel(getConfig().radiusByLevel, level);
    Loc at = player.location().add(0D, getConfig().chestHeight, 0D);
    List<LivingRef> burned = NetherKit.blast(this, player, at, radius, byLevel(getConfig().damageByLevel, level),
        getConfig().edgeShare, getConfig().searTicks, getConfig().knockback, 0D,
        (LivingRef living) -> WitchsShelf.hostile(living));
    pushPlayers(player, at, radius);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    cue(at, new FxCue(NetherDeclarations.Cues.BURNING_DRAUGHT, FxArgs.builder()
            .number("radius", radius)
            .integer("hits", burned.size())
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          int marks = Math.max(8, (int) Math.round(radius * 4D));
          for (int mark = 0; mark < marks; mark++) {
            double angle = (Math.PI * 2D * mark) / marks;
            fallback.particle(Particles.FLAME, 1, Math.cos(angle) * radius * 0.7D, 0D, Math.sin(angle) * radius * 0.7D,
                0.05D, 0.02D);
          }
          fallback.sound(Sounds.ENTITY_BLAZE_SHOOT, 0.6F, 0.9F);
        });
    return burned.isEmpty() ? Outcome.QUIET : Outcome.INSTANT;
  }

  /** Players the owner may fight are thrown back and take nothing else. */
  private void pushPlayers(PlayerRef owner, Loc at, double radius) {
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof PlayerRef && !candidate.isDead())) {
      PlayerRef other = (PlayerRef) entity;
      if (other.uuid().equals(owner.uuid()) || TargetRules.isAlly(owner, other) || isProtectedFriendly(owner, other)
          || !canDamageTarget(owner, other)
          || other.location().position().distance(at.position()) > radius) {
        continue;
      }
      Vec3 away = other.location().position().subtract(at.position()).withY(0D).normalize()
          .multiply(getConfig().knockback);
      other.setVelocity(other.velocity().add(away.x(), Math.min(0.4D, getConfig().knockback * 0.4D), away.z()));
    }
  }

  @ConfigDescription("Drinking a potion in a fight sends a ring of fire out from you that hurts, throws back and sears hostile creatures.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the ring in blocks, at levels 1, 2 and 3.", impact = "Higher values clear a wider space.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Damage the ring deals to hostile creatures, at levels 1, 2 and 3.", impact = "Higher values hurt harder.")
    double[] damageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Share of the damage left at the edge of the ring, from 0 to 1.", impact = "Lower values make the edge weaker than the middle.")
    double edgeShare = 1D;
    @ConfigDoc(value = "How long hostile creatures sear after the ring, in ticks.", impact = "Higher values burn them longer.")
    int searTicks = 60;
    @ConfigDoc(value = "How hard the ring pushes creatures away.", impact = "Higher values throw them farther.")
    double knockback = 1D;
    @ConfigDoc(value = "How long after a hit given or taken a drink still counts as in a fight, in milliseconds.", impact = "Higher values allow the ring later after a fight.")
    long combatWindowMillis = 5000L;
    @ConfigDoc(value = "Height above your feet the ring starts at, in blocks.", impact = "Changes where the ring is centred.")
    double chestHeight = 1D;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
