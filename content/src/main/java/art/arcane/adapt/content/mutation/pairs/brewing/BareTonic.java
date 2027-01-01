package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Brewing leading Unarmed, third ability: potions you brewed and drink soon after a bare-hand hit last longer on you. */
public final class BareTonic extends PairAbility<BareTonic.Config> {
  private final Map<UUID, Long> lastBareHit = new ConcurrentHashMap<>();

  public BareTonic(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().longerByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    Long hit = lastBareHit.get(player.uuid());
    if (!e.isCancelled() && hit != null && AdaptApi.platform().host().currentTick() - hit <= getConfig().recentHitMillis / 50L
        && getActiveLevel(player) > 0 && Brews.brewedBy(e.item(), player)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e);
    if (combat != null && (combat.mainHand() == null || combat.mainHand().isEmpty())
        && combat.target().has(EntityTrait.ENEMY) && !combat.target().has(EntityTrait.ARMOR_STAND)) {
      lastBareHit.put(combat.attacker().uuid(), AdaptApi.platform().host().currentTick());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lastBareHit.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    List<EffectInstance> effects = e == null ? List.of() : Brews.effects(e.item());
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    double longer = 1D + byLevel(getConfig().longerByLevel, use.level());
    List<EffectInstance> stretched = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      stretched.add(Brews.stretched(effect, longer));
    }
    Rgb color = BrewFx.color(e.item());
    ItemRef drink = e.item().copy();
    Brews.setEffects(drink, stretched);
    e.setItem(drink);
    PlayerRef player = use.player();
    Hand free = e.hand() == Hand.OFF_HAND ? Hand.MAIN_HAND : Hand.OFF_HAND;
    Vec3 body = BrewFx.body(player);
    FxArgs args = FxArgs.builder().color("color", color).text("free", free == Hand.MAIN_HAND ? "main" : "off")
        .vector("direction", body).build();
    Vec3 mouth = body.multiply(0.4D).add(0D, 1.45D, 0D);
    Vec3 wrist = FxAnchors.side(player, free).multiply(0.38D).add(0D, 0.75D, 0D);
    cue(player, new FxCue(BrewingDeclarations.Cues.FIST_BADGE, args), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(BrewFx.swirl(color), 3, mouth.x(), mouth.y(), mouth.z(), 0.05D, 0.02D)
            .particle(Particles.POOF, 2, wrist.x(), wrist.y(), wrist.z(), 0.04D, 0.01D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Potions you brewed and drink soon after a bare-hand hit last longer on you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much longer your brews last after a bare-hand hit, at levels 1, 2 and 3.", impact = "Higher values reward drinking between punches.")
    double[] longerByLevel = {0.35D, 0.65D, 1D};
    @ConfigDoc(value = "How long after a bare-hand hit a drink still counts, in milliseconds.", impact = "Higher values allow slower drinks between punches.")
    long recentHitMillis = 8_000L;
  }
}
