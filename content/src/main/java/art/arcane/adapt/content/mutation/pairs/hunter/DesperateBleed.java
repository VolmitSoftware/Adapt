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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Swords, third ability: the wound Witherblade opens, which stands in for Bloody Blade, lasts longer the
 * lower your health is when you strike.
 */
public final class DesperateBleed extends PairAbility<DesperateBleed.Config> {
  private static final Id WITHER = Id.minecraft("wither");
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
    if (player.health() < player.maxHealth()) {
      fire(player, combat.target(), null, false);
    }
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
    long extra = Math.round(byLevel(getConfig().extraMillisByLevel, use.level()) * missing);
    if (extra < 50L || !HunterKit.boost(target, WITHER, 0, 1D, (int) (extra / 50L))) {
      return Outcome.MISSED;
    }
    witherblade.stopHealing(target, target.effect(WITHER).durationTicks() * 50L);
    cue(target, new FxCue(HunterPairCues.DESPERATE_BLEED, FxArgs.builder()
        .color("tint", new Rgb((int) Math.round(154 - 90 * missing), (int) Math.round(18 - 10 * missing), (int) Math.round(24 - 12 * missing)))
        .integer("drips", 1 + (int) Math.round(missing * 4D)).number("mid", target.height() * 0.6D).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Witherblade's wound lasts longer the lower your health is.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wound time added near zero health at levels 1, 2 and 3, in milliseconds.", impact = "Higher values make desperate wounds last longer.")
    long[] extraMillisByLevel = {1_000L, 2_000L, 3_000L};
  }
}
