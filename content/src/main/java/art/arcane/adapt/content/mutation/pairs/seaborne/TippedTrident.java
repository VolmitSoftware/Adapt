package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Seaborne leading Brewing, second ability: a trident thrown with your own potion in the off hand is dipped in it. */
public final class TippedTrident extends PairAbility<TippedTrident.Config> {
  private static final DataKey<List<String>> COATING = DataKey.adapt("seaborne_tipped_trident", DataCodecs.STRING_LIST);
  private static final DataKey<Integer> HITS = DataKey.adapt("seaborne_tipped_trident_hits", DataCodecs.INT);
  private static final DataKey<Integer> DOSE = DataKey.adapt("seaborne_tipped_trident_dose", DataCodecs.INT);
  private static final int MAX_EFFECTS = 4;

  public TippedTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().hitsByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().doseTicksByLevel, level) * 50L, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef trident = e.projectile();
    PlayerRef player = SeaborneKit.thrower(trident);
    if (player == null || getActiveLevel(player) <= 0 || effects(player.inventory().offHand()).isEmpty()) {
      return;
    }
    fire(player, null, trident.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef trident) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    List<String> coating = trident.data().get(COATING);
    Integer hits = trident.data().get(HITS);
    Integer dose = trident.data().get(DOSE);
    if (coating == null || hits == null || dose == null || hits <= 0) {
      return;
    }
    if (hits <= 1) {
      trident.data().remove(COATING);
      trident.data().remove(HITS);
      trident.data().remove(DOSE);
    } else {
      trident.data().set(HITS, hits - 1);
    }
    List<EffectInstance> doses = new ArrayList<>();
    for (String entry : coating) {
      String[] parts = entry.split("\\|");
      Id type = Id.tryParse(parts[0]);
      if (type != null) {
        doses.add(EffectInstance.of(type, dose, parts.length > 1 ? Integer.parseInt(parts[1]) : 0));
      }
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      for (EffectInstance effect : doses) {
        target.addEffect(effect);
      }
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileLaunchEvent e = context(ProjectileLaunchEvent.class);
    PlayerRef player = use.player();
    ItemRef potion = player.inventory().offHand();
    List<EffectInstance> effects = effects(potion);
    if (e == null || effects.isEmpty() || !Brews.brewedBy(potion, player)) {
      return Outcome.MISSED;
    }
    List<String> coating = new ArrayList<>();
    for (EffectInstance effect : effects) {
      if (coating.size() < MAX_EFFECTS) {
        coating.add(effect.type().toString() + "|" + effect.amplifier());
      }
    }
    ProjectileRef trident = e.projectile();
    Fx.attach(this, trident, new FxCue(SeaborneDeclarations.Cues.TIPPED_TRIDENT, FxArgs.builder()
        .id("effect", effects.get(0).type()).build()), FxKind.AESTHETIC, player);
    trident.data().set(COATING, coating);
    trident.data().set(HITS, byLevel(getConfig().hitsByLevel, use.level()));
    trident.data().set(DOSE, byLevel(getConfig().doseTicksByLevel, use.level()));
    if (potion.amount() <= 1) {
      player.inventory().setOffHand(AdaptApi.platform().host().items().empty());
    } else {
      potion.setAmount(potion.amount() - 1);
      player.inventory().setOffHand(potion);
    }
    cue(player.location().add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.POTION_COAT, FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.WITCH, 8, 0D, 0D, 0D, 0.3D, 0D)
        .sound(Sounds.ENTITY_WITCH_THROW, 0.5F, 1.3F));
    return Outcome.INSTANT;
  }

  private static List<EffectInstance> effects(ItemRef item) {
    if (item == null || item.isEmpty()) {
      return List.of();
    }
    Optional<PotionContents> contents = item.potionContents();
    if (contents.isEmpty()) {
      return List.of();
    }
    List<EffectInstance> effects = new ArrayList<>(contents.get().customEffects());
    if (contents.get().potion() != null) {
      for (EffectInstance base : AdaptApi.platform().host().registries().potionEffects(contents.get().potion())) {
        if (effects.stream().noneMatch((EffectInstance custom) -> custom.type().equals(base.type()))) {
          effects.add(base);
        }
      }
    }
    return effects;
  }

  @ConfigDescription("A trident thrown with a potion in your off hand carries it: its next hits give the target a short dose.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hits the dipped trident doses at levels 1, 2 and 3.", impact = "Higher values make one potion last more hits.")
    int[] hitsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks of the potion's effect each hit gives at levels 1, 2 and 3.", impact = "Higher values give longer doses.")
    int[] doseTicksByLevel = {80, 100, 120};
  }
}
