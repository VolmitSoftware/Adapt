package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Enchanting, third ability: while you follow a mob on your blood trail, the action bar names the
 * enchantments on its gear.
 */
public final class RuneTrail extends PairAbility<RuneTrail.Config> {
  private static final Rgb GLYPHS = new Rgb(90, 140, 255);
  private final Map<UUID, UUID> reading = playerState();

  public RuneTrail(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
    setInterval(2000);
    requires(StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int shown = byLevel(getConfig().shownByLevel, level);
    statLore(v, shown >= getConfig().allAt ? Text.key(PairMessages.signatureKey(getSlot()) + ".all").resolve() : shown, 1);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> read(player));
      }
    }
  }

  private void read(PlayerRef player) {
    EntityRef prey = getActiveLevel(player) <= 0 ? null : HunterKit.nearestTrailed(player);
    if (!(prey instanceof LivingRef quarry) || HunterKit.gearEnchantments(quarry).isEmpty()) {
      reading.remove(player.uuid());
      return;
    }
    if (quarry.uuid().equals(reading.get(player.uuid()))) {
      show(player, quarry, getActiveLevel(player));
      return;
    }
    fire(player, quarry, null, false);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack == null || !(attack.target() instanceof LivingRef quarry) || quarry instanceof PlayerRef) {
      return;
    }
    PlayerRef player = attack.attacker();
    int level = getActiveLevel(player);
    if (level > 0 && quarry.uuid().equals(reading.get(player.uuid())) && HunterKit.trailed(player, quarry)
        && canDamageTarget(player, quarry) && !HunterKit.gearEnchantments(quarry).isEmpty()) {
      e.setDamage(e.damage() * (1D + byLevel(getConfig().bonusByLevel, level)));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef quarry = use.target();
    if (quarry == null) {
      return Outcome.MISSED;
    }
    reading.put(use.player().uuid(), quarry.uuid());
    show(use.player(), quarry, use.level());
    return Outcome.INSTANT;
  }

  private void show(PlayerRef player, LivingRef quarry, int level) {
    int shown = byLevel(getConfig().shownByLevel, level);
    List<String> runes = new ArrayList<>();
    for (Map.Entry<Id, Integer> rune : HunterKit.gearEnchantments(quarry).entrySet()) {
      if (shown < getConfig().allAt && runes.size() >= shown) {
        break;
      }
      runes.add(Format.capitalizeWords(rune.getKey().path().replace('_', ' ')).trim() + " " + rune.getValue());
    }
    MarkPort marks = MarkPort.current();
    if (marks.renders(player) && marks.entityText(HunterFidelity.MARKS, "rune_trail", player, quarry, runes,
        MarkStyle.outline(GLYPHS).seenThroughWalls(), 50)) {
      return;
    }
    HudStatus.show(player, this, Text.key(PairMessages.signatureKey(getSlot()) + ".readout")
        .with("name", Format.capitalizeWords(quarry.type().path().replace('_', ' ')).trim())
        .with("runes", String.join(", ", runes)));
  }

  @ConfigDescription("Read the enchantments on a tracked mob and strike it harder while its gear and trail are visible to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bonus damage to the enchanted mob whose gear you are reading.", impact = "Higher values make the tracked mob easier to defeat.")
    double[] bonusByLevel = {0.15D, 0.25D, 0.4D};
    @ConfigDoc(value = "Enchantments named at levels 1, 2 and 3; the all-at value or more names every one.", impact = "Higher values read more of the gear.")
    int[] shownByLevel = {1, 2, 99};
    @ConfigDoc(value = "Count at which every enchantment is named.", impact = "Lower values name all enchantments at a lower level.")
    int allAt = 99;
  }
}
