package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterSnareLine;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Hunter, third ability: a mob held in your Hunter's Snare cannot see you, so your first hit on it
 * lands as an Assassinate, at a share of Assassinate's multiplier.
 */
public final class SnareAmbush extends PairAbility<SnareAmbush.Config> {
  private static final String ROOT = "root";
  private static final Rgb SNARE_LINE = new Rgb(122, 143, 74);
  private static final int LINE_TICKS = 20;
  private static final List<Id> SNARE_OWNERS = List.of(HunterSnareLine.ID, StalkersTrail.ID);

  private final Set<String> opened = ConcurrentHashMap.newKeySet();

  public SnareAmbush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().multiplierShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !snared(combat.target())
        || opened.contains(combat.attacker().uuid() + ":" + combat.target().uuid())) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    if (opened.size() > getConfig().maxRemembered) {
      opened.clear();
    }
    opened.add(use.player().uuid() + ":" + target.uuid());
    double share = byLevel(getConfig().multiplierShareByLevel, use.level());
    e.setDamage(e.damage() * (1D + ((getConfig().assassinateMultiplier - 1D) * share)));
    UnarmedFx.line(getId().toString(), target.uuid().toString(), use.player(), target.location().add(0, 0.2D, 0),
        use.player().location().add(0, 1, 0), SNARE_LINE, LINE_TICKS);
    cue(target.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("snare_open")), FxPriority.COMBAT,
        FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx.burst(Particles.CRIT, 12, 0.35D));
    return Outcome.INSTANT;
  }

  /** Whether a Hunter's Snare root holds the mob: its movement speed carries a snare's root modifier. */
  static boolean snared(LivingRef mob) {
    for (Id owner : SNARE_OWNERS) {
      if (mob.modifier(Attributes.MOVEMENT_SPEED, AdaptAttributeService.get().modifierKey(owner.toString(), ROOT)) != null) {
        return true;
      }
    }
    return false;
  }

  @Override
  public void unregister() {
    opened.clear();
    super.unregister();
  }

  @ConfigDescription("Your first hit on a mob held in your snare lands as an Assassinate.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Assassinate's multiplier the first hit gets at levels 1, 2 and 3.", impact = "Higher values make the opener hit harder.")
    double[] multiplierShareByLevel = {0.75D, 0.9D, 1D};
    @ConfigDoc(value = "Assassinate's damage multiplier the opener borrows.", impact = "Higher values make every opener hit harder.")
    double assassinateMultiplier = 2D;
    @ConfigDoc(value = "Attacker and mob pairs remembered as opened before the record is cleared.", impact = "Bounds memory.")
    int maxRemembered = 4096;
  }
}
