package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Tragoul, third ability: Hungry Shield no longer stops at your last food; past that point it takes
 * the rest of its share of a hit from your Crimson Tide blood reservoir.
 */
public final class HungryReservoir extends PairAbility<HungryReservoir.Config> {
  private final Map<UUID, Hit> hits = new ConcurrentHashMap<>();

  public HungryReservoir(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(IronStomach.ID, CrimsonTide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerBloodByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0 && e.damage() > 0D) {
      hits.put(player.uuid(), new Hit(e.damage(), player.foodLevel() + player.saturation()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Hit hit = hits.remove(player.uuid());
    if (hit != null && player.foodLevel() + player.saturation() <= HerbalismHungerShield.MIN_FOOD + 0.5D) {
      fire(player, null, player.location(), false, new Shielded(e, hit));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Shielded shielded = context(Shielded.class);
    PlayerRef player = use.player();
    IronStomach stomach = PairAbility.owned(IronStomach.ID, IronStomach.class);
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    int stomachLevel = stomach == null || !stomach.isEnabled() ? 0 : stomach.getActiveLevel(player);
    if (shielded == null || stomachLevel <= 0 || tide == null || !tide.isEnabled() || tide.getActiveLevel(player) <= 0) {
      return Outcome.MISSED;
    }
    EntityDamageEvent e = shielded.event();
    double fromFood = Math.max(0D, shielded.hit().food() - (player.foodLevel() + player.saturation()));
    double wanted = (shielded.hit().damage() * stomach.getEffectiveness(stomachLevel)) - fromFood;
    double perBlood = byLevel(getConfig().damagePerBloodByLevel, use.level());
    if (wanted <= 0D || perBlood <= 0D || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    double blood = tide.draw(player, Math.min(wanted, e.damage()) / perBlood);
    double absorbed = blood * perBlood;
    if (absorbed <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(Math.max(0D, e.damage() - absorbed));
    cue(player.location().add(0D, 1D, 0D), new FxCue(Id.adapt("herbalism/blood_absorb"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> NatureLooks.creepRig(this, player.location(), 0.2D, 0.8D, 12, Id.minecraft("red_carpet"),
            FxKind.AESTHETIC, player));
    return Outcome.INSTANT;
  }

  private record Hit(double damage, double food) {
  }

  private record Shielded(EntityDamageEvent event, Hit hit) {
  }

  @ConfigDescription("Past your last food, Hungry Shield takes the rest of its share of a hit from your blood reservoir.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage soaked per point of blood at levels 1, 2 and 3.", impact = "Higher values make the reservoir last longer.")
    double[] damagePerBloodByLevel = {1D, 1.5D, 2D};
  }
}
