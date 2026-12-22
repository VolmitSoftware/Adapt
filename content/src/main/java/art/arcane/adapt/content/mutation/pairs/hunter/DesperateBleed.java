package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Swords, third ability: the wound Witherblade opens, which stands in for Bloody Blade, lasts longer the
 * lower your health is when you strike.
 */
public final class DesperateBleed extends PairAbility<DesperateBleed.Config> {
  private static final Id WITHER = Id.minecraft("wither");
  private static final Id DRIP = Id.minecraft("block.pointed_dripstone.drip_water");
  private final Set<UUID> withering = ConcurrentHashMap.newKeySet();

  public DesperateBleed(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_fungus"));
    requires(Witherblade.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().extraMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof LivingRef target && target.hasEffect(WITHER)) {
      withering.add(target.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    boolean already = withering.remove(e.entity().uuid());
    if (e.isCancelled() || already) {
      return;
    }
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || !combat.target().hasEffect(WITHER) || HunterKit.level(combat.attacker(), Witherblade.ID) <= 0) {
      return;
    }
    PlayerRef player = combat.attacker();
    fire(player, combat.target(), null, false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    Witherblade witherblade = PairAbility.owned(Witherblade.ID, Witherblade.class);
    if (target == null || witherblade == null) {
      return Outcome.MISSED;
    }
    double missing = 1D - Math.max(0D, Math.min(1D, player.health() / player.maxHealth()));
    long extra = Math.round(byLevel(getConfig().extraMillisByLevel, use.level())
        * (target instanceof PlayerRef ? missing : Math.max(0.5D, missing)));
    if (extra < 50L || !HunterKit.boost(target, WITHER, 0, 1D, (int) (extra / 50L))) {
      return Outcome.MISSED;
    }
    witherblade.stopHealing(target, target.effect(WITHER).durationTicks() * 50L);
    Rgb tint = woundTint(missing);
    int drips = 1 + (int) Math.round(missing * 4D);
    double mid = target.height() * 0.6D;
    Vec3 toward = target.location().position().subtract(player.location().position());
    FxArgs.Builder args = FxArgs.builder().color("tint", tint).integer("drips", drips).number("mid", mid)
        .vector("direction", new Vec3(toward.x(), 0D, toward.z())).number("half_width", target.width() * 0.5D);
    Loc ground = GearRigs.floor(target.location());
    if (ground != null) {
      args.vector("ground", ground.position());
    }
    cue(target, new FxCue(HunterPairCues.DESPERATE_BLEED, args.build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter
            .particle(Particles.dust(tint, 0.7F), drips, 0D, mid, 0D, 0.15D, 0D)
            .particle(Particles.DAMAGE_INDICATOR, 1, 0D, mid, 0D, 0D, 0D)
            .sound(DRIP, 0.5F, 0.7F));
    return Outcome.INSTANT;
  }

  /** Hunter's blood, darker the nearer to death the strike was made: full health keeps the material colour. */
  static Rgb woundTint(double missing) {
    Rgb blood = SkillMaterial.HUNTER_BLOOD;
    double keep = 1D - 0.45D * Math.max(0D, Math.min(1D, missing));
    return new Rgb((int) Math.round(blood.red() * keep), (int) Math.round(blood.green() * keep), (int) Math.round(blood.blue() * keep));
  }

  @ConfigDescription("Witherblade wounds on monsters last at least half the extra time even at full health. Missing health deepens the wound, including against players.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wound time added near zero health at levels 1, 2 and 3, in milliseconds.", impact = "Higher values make desperate wounds last longer.")
    long[] extraMillisByLevel = {1_000L, 2_000L, 3_000L};
  }
}
