package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.engine.masterwork.MasterworkGroups;
import art.arcane.adapt.engine.mutation.upgrade.SkillUpgrades;
import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.engine.player.ProgressEvents;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerAdaptation;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AdaptationLearningTransaction {
  private static final String REFUND_RECEIPT_PREFIX = "vault-learning-refund-";
  private static final String PENDING_REFUND_KEY = "vault-learning-pending-refund";
  private static final AtomicBoolean MISSING_PROVIDER_WARNED = new AtomicBoolean(false);

  private AdaptationLearningTransaction() {
  }

  /**
   * Learns {@code adaptation} up to {@code targetLevel}. For a player who learns it in a masterwork group, the whole
   * group goes up: each level is paid by its dearest member and the other members rise with it for free.
   */
  public static Result learn(Adaptation<?> adaptation, PlayerRef player, int targetLevel, boolean bypassCosts) {
    List<Adaptation<?>> group = groupMembers(adaptation, player);
    return group.isEmpty() ? learnOne(adaptation, player, targetLevel, bypassCosts)
        : learnGroup(group, player, targetLevel, bypassCosts);
  }

  /**
   * Unlearns {@code adaptation} down to {@code targetLevel}. For a player who learns it in a masterwork group, the whole
   * group comes down, and each member refunds only the levels it paid for.
   */
  public static Result unlearn(Adaptation<?> adaptation, PlayerRef player, int targetLevel, boolean bypassCosts) {
    List<Adaptation<?>> group = groupMembers(adaptation, player);
    return group.isEmpty() ? unlearnOne(adaptation, player, targetLevel, bypassCosts)
        : unlearnGroup(group, player, targetLevel, bypassCosts);
  }

  private static List<Adaptation<?>> groupMembers(Adaptation<?> adaptation, PlayerRef player) {
    if (adaptation == null || player == null) {
      return List.of();
    }
    AdaptPlayer adaptPlayer = AdaptCore.get().getAdaptServer().getPlayer(player);
    return adaptPlayer == null ? List.of() : MasterworkGroups.activeMembers(adaptPlayer.getData(), adaptation);
  }

  private static Result learnGroup(List<Adaptation<?>> members, PlayerRef player, int targetLevel, boolean bypassCosts) {
    AdaptPlayer adaptPlayer = AdaptCore.get().getAdaptServer().getPlayer(player);
    PlayerSkillLine skillLine = adaptPlayer.getSkillLine(SkillHost.lineKey(members.getFirst().getSkill()));
    if (skillLine == null) {
      return Result.SKILL_LINE_UNAVAILABLE;
    }
    int current = MasterworkGroups.level(skillLine, members);
    int target = Math.min(targetLevel, MasterworkGroups.maxLevel(members));
    if (target <= current) {
      return Result.NO_CHANGE;
    }
    if (!AdaptationRequirements.missing(members, adaptPlayer.getData()).isEmpty()) {
      return Result.REQUIREMENTS_MISSING;
    }
    Result result = Result.NO_CHANGE;
    for (int level = current + 1; level <= target; level++) {
      Adaptation<?> payer = MasterworkGroups.payer(members, level);
      Result paid = learnOne(payer, player, level, bypassCosts);
      if (paid != Result.LEARNED) {
        return result == Result.LEARNED ? result : paid;
      }
      for (Adaptation<?> member : members) {
        if (member != payer) {
          int held = skillLine.getAdaptationLevel(member.getId().toString());
          int raised = Math.min(level, member.getMaxLevel());
          if (learnOne(member, player, raised, true) == Result.LEARNED) {
            skillLine.markGroupLevels(member, held, raised);
          }
        }
      }
      result = Result.LEARNED;
    }
    return result;
  }

  private static Result unlearnGroup(List<Adaptation<?>> members, PlayerRef player, int targetLevel, boolean bypassCosts) {
    AdaptPlayer adaptPlayer = AdaptCore.get().getAdaptServer().getPlayer(player);
    PlayerSkillLine skillLine = adaptPlayer.getSkillLine(SkillHost.lineKey(members.getFirst().getSkill()));
    if (skillLine == null) {
      return Result.SKILL_LINE_UNAVAILABLE;
    }
    int target = Math.max(0, targetLevel);
    if (target >= MasterworkGroups.level(skillLine, members)) {
      return Result.NO_CHANGE;
    }
    if (!bypassCosts) {
      for (Adaptation<?> member : members) {
        if (skillLine.getAdaptationLevel(member.getId().toString()) <= target) {
          continue;
        }
        if (member.isPermanent()) {
          return Result.PERMANENT;
        }
        if (!AdaptationRequirements.dependents(member, adaptPlayer.getData(), target).isEmpty()) {
          return Result.REQUIRED_BY_DEPENDENTS;
        }
      }
    }
    Result result = Result.NO_CHANGE;
    for (Adaptation<?> member : members.reversed()) {
      if (skillLine.getAdaptationLevel(member.getId().toString()) > target) {
        Result lowered = unlearnOne(member, player, target, bypassCosts);
        if (lowered == Result.UNLEARNED || result == Result.NO_CHANGE) {
          result = lowered;
        }
      }
    }
    return result;
  }

  private static Result learnOne(Adaptation<?> adaptation, PlayerRef player, int targetLevel, boolean bypassCosts) {
    if (adaptation == null || player == null) {
      return Result.SKILL_LINE_UNAVAILABLE;
    }
    AdaptPlayer adaptPlayer = AdaptCore.get().getAdaptServer().getPlayer(player);
    if (adaptPlayer == null) {
      return Result.SKILL_LINE_UNAVAILABLE;
    }
    int floor = SkillUpgrades.keptFloor(adaptation, adaptPlayer.getData());
    if (floor <= 0 && !SkillUpgrades.holdable(adaptation, adaptPlayer.getData())) {
      return Result.SKILL_LINE_UNAVAILABLE;
    }
    PlayerSkillLine skillLine = adaptPlayer.getSkillLine(SkillHost.lineKey(adaptation.getSkill()));
    if (skillLine == null) {
      return Result.SKILL_LINE_UNAVAILABLE;
    }
    settlePendingRefund(player, skillLine);
    int currentLevel = skillLine.getAdaptationLevel(adaptation.getId().toString());
    boolean regionGranted = isRegionGranted(skillLine, adaptation.getId().toString());
    int paidLevel = Math.max(floor, regionGranted ? 0 : currentLevel);
    int normalizedTarget = Math.max(0, Math.min(targetLevel, adaptation.getMaxLevel()));
    if (normalizedTarget <= paidLevel) {
      return Result.NO_CHANGE;
    }
    if (!AdaptationRequirements.missing(adaptation, adaptPlayer.getData()).isEmpty()) {
      return Result.REQUIREMENTS_MISSING;
    }
    int knowledgeCost = adaptation.getCostFor(normalizedTarget, paidLevel);
    int powerCost = adaptation.getPowerCostFor(normalizedTarget - floor, paidLevel - floor);
    if (!bypassCosts && powerCost > 0 && !adaptPlayer.getData().hasPowerAvailable(powerCost)) {
      return Result.INSUFFICIENT_POWER;
    }
    if (!bypassCosts && skillLine.getKnowledge() < knowledgeCost) {
      return Result.INSUFFICIENT_KNOWLEDGE;
    }
    if (!ProgressEvents.learn(player, adaptation.getId(), skillLine.getLine(), currentLevel, normalizedTarget,
        bypassCosts ? 0L : knowledgeCost, bypassCosts)) {
      return Result.CANCELLED;
    }

    LearningEconomyPort.Charge charge = null;
    double moneyPerKnowledge = activeMoneyPerKnowledge();
    double refundPercent = activeRefundPercent();
    if (!bypassCosts && knowledgeCost > 0 && moneyPerKnowledge > 0D) {
      LearningEconomyPort economy = availableEconomy();
      if (economy != null) {
        double amount = knowledgeCost * moneyPerKnowledge;
        LearningEconomyPort.Withdrawal result = economy.withdraw(
            player.uuid(),
            amount,
            "Adapt learning " + adaptation.getId().toString() + " for " + player.uuid()
        );
        if (!result.successful()) {
          return switch (result.status()) {
            case INSUFFICIENT_FUNDS -> Result.INSUFFICIENT_FUNDS;
            case VAULT_UNAVAILABLE, PROVIDER_UNAVAILABLE -> Result.ECONOMY_UNAVAILABLE;
            case SUCCESS, INVALID_AMOUNT, TRANSACTION_FAILED -> Result.ECONOMY_FAILED;
          };
        }
        charge = result.charge();
      }
    }

    if (!bypassCosts && !skillLine.spendKnowledge(knowledgeCost)) {
      refundCharge(charge, player, skillLine, adaptation.getId().toString());
      return Result.INSUFFICIENT_KNOWLEDGE;
    }

    try {
      skillLine.setAdaptation(adaptation, normalizedTarget);
      skillLine.markGrantedLevels(adaptation, paidLevel, normalizedTarget,
          bypassCosts || AdaptDebugMode.isActive(player));
      if (regionGranted) {
        markRegionGranted(skillLine, adaptation.getId().toString(), false);
      }
      if (charge != null && refundPercent > 0D) {
        storeRefundReceipts(
            skillLine,
            adaptation.getId().toString(),
            adaptation,
            paidLevel,
            normalizedTarget,
            moneyPerKnowledge,
            refundPercent
        );
      }
      if (charge != null) {
        charge.commit();
      }
      return Result.LEARNED;
    } catch (RuntimeException exception) {
      clearRefundReceipts(skillLine, adaptation.getId().toString(), paidLevel, normalizedTarget);
      skillLine.setAdaptation(adaptation, currentLevel);
      if (regionGranted) {
        markRegionGranted(skillLine, adaptation.getId().toString(), true);
      }
      if (!bypassCosts) {
        skillLine.giveKnowledge(knowledgeCost);
      }
      refundCharge(charge, player, skillLine, adaptation.getId().toString());
      throw exception;
    }
  }

  private static Result unlearnOne(Adaptation<?> adaptation, PlayerRef player, int targetLevel, boolean bypassCosts) {
    if (adaptation == null || player == null) {
      return Result.SKILL_LINE_UNAVAILABLE;
    }
    AdaptPlayer adaptPlayer = AdaptCore.get().getAdaptServer().getPlayer(player);
    if (adaptPlayer == null) {
      return Result.SKILL_LINE_UNAVAILABLE;
    }
    PlayerSkillLine skillLine = adaptPlayer.getSkillLine(SkillHost.lineKey(adaptation.getSkill()));
    if (skillLine == null) {
      return Result.SKILL_LINE_UNAVAILABLE;
    }
    settlePendingRefund(player, skillLine);
    int floor = SkillUpgrades.keptFloor(adaptation, adaptPlayer.getData());
    int currentLevel = skillLine.getAdaptationLevel(adaptation.getId().toString());
    int normalizedTarget = Math.max(floor, targetLevel);
    if (normalizedTarget >= currentLevel) {
      return Result.NO_CHANGE;
    }
    if (adaptation.isPermanent() && !bypassCosts) {
      return Result.PERMANENT;
    }
    if (!bypassCosts && !AdaptationRequirements.dependents(adaptation, adaptPlayer.getData(), normalizedTarget).isEmpty()) {
      return Result.REQUIRED_BY_DEPENDENTS;
    }

    int paidLevel = isRegionGranted(skillLine, adaptation.getId().toString()) ? 0 : currentLevel;
    int refundFloor = Math.min(normalizedTarget, paidLevel);
    int knowledgeRefund = AdaptationHost.refundCostFor(adaptation,
        skillLine.getAdaptation(adaptation.getId().toString()), refundFloor, paidLevel);
    boolean refunds = !bypassCosts && !AdaptConfig.get().isHardcoreNoRefunds();
    if (!ProgressEvents.unlearn(player, adaptation.getId(), skillLine.getLine(), currentLevel,
        normalizedTarget > floor ? normalizedTarget : 0, refunds ? knowledgeRefund : 0L, bypassCosts)) {
      return Result.CANCELLED;
    }
    double vaultRefund = refundReceiptAmount(skillLine, adaptation.getId().toString(), refundFloor, paidLevel);
    if (normalizedTarget > floor) {
      skillLine.setAdaptation(adaptation, normalizedTarget);
    } else {
      skillLine.setAdaptation(adaptation, 0);
      if (floor > 0) {
        adaptation.onLevelChanged(player, floor);
      }
    }
    if (refunds) {
      skillLine.giveKnowledge(knowledgeRefund);
      refundOrQueue(player, skillLine, vaultRefund, adaptation.getId().toString());
    }
    clearRefundReceipts(skillLine, adaptation.getId().toString(), normalizedTarget, currentLevel);
    if (bypassCosts) {
      AdaptationRequirements.forfeitLevels(
          List.of(new AdaptationRequirements.Lowering(adaptation, paidLevel)),
          adaptPlayer.getData(),
          player.name(),
          false
      );
    }
    return Result.UNLEARNED;
  }

  /**
   * Gives back what a refunding unlearn of {@code adaptation} from its level down to {@code floor} would: the knowledge
   * of its paid levels and their Vault receipts. The caller removes the levels afterwards. A null {@code player} queues
   * the Vault refund for the next learn or unlearn.
   */
  public static void refundRemoved(Adaptation<?> adaptation, PlayerSkillLine skillLine, int floor, PlayerRef player) {
    PlayerAdaptation held = skillLine.getAdaptation(adaptation.getId().toString());
    if (held == null || held.isRegionGranted() || AdaptConfig.get().isHardcoreNoRefunds()) {
      return;
    }
    String adaptationName = adaptation.getId().toString();
    skillLine.giveKnowledge(AdaptationHost.refundCostFor(adaptation, held, floor, held.getLevel()));
    refundOrQueue(player, skillLine, refundReceiptAmount(skillLine, adaptationName, floor, held.getLevel()),
        adaptationName);
  }

  /**
   * Pays back the Vault receipts {@code adaptation} holds for its levels above {@code floor} up to {@code level} and
   * forgets them. The caller removes the levels. A null {@code player} queues the refund for the next learn or unlearn.
   */
  public static void refundReceipts(Adaptation<?> adaptation, PlayerSkillLine skillLine, int floor, int level, PlayerRef player) {
    String adaptationName = adaptation.getId().toString();
    refundOrQueue(player, skillLine, refundReceiptAmount(skillLine, adaptationName, floor, level), adaptationName);
    clearRefundReceipts(skillLine, adaptationName, floor, level);
  }

  static String formattedLearnCost(int knowledgeCost) {
    double rate = activeMoneyPerKnowledge();
    LearningEconomyPort economy = currentEconomy();
    if (rate <= 0D || economy == null || !economy.isAvailable()) {
      return "";
    }
    return economy.format(knowledgeCost * rate);
  }

  static String formattedRefund(Adaptation<?> adaptation, PlayerRef player, int targetLevel, int currentLevel) {
    if (adaptation == null || player == null) {
      return "";
    }
    AdaptPlayer adaptPlayer = AdaptCore.get().getAdaptServer().getPlayer(player);
    if (adaptPlayer == null) {
      return "";
    }
    PlayerSkillLine skillLine = adaptPlayer.getSkillLine(SkillHost.lineKey(adaptation.getSkill()));
    if (skillLine == null) {
      return "";
    }
    double refund = refundReceiptAmount(skillLine, adaptation.getId().toString(), targetLevel, currentLevel);
    LearningEconomyPort economy = currentEconomy();
    if (refund <= 0D || economy == null) {
      return "";
    }
    return economy.format(refund);
  }

  static boolean isConfigured() {
    AdaptConfig.LearningEconomy config = AdaptConfig.get().getLearningEconomy();
    return config != null && config.isEnabled() && positiveFinite(config.getMoneyPerKnowledge()) > 0D;
  }

  static void clearRefundReceipts(
      PlayerSkillLine skillLine,
      String adaptationName,
      int targetLevel,
      int currentLevel
  ) {
    for (int level = targetLevel + 1; level <= currentLevel; level++) {
      skillLine.getStorage().remove(receiptKey(adaptationName, level));
    }
  }

  private static boolean isRegionGranted(PlayerSkillLine skillLine, String adaptationName) {
    PlayerAdaptation stored = skillLine.getAdaptation(adaptationName);
    return stored != null && stored.isRegionGranted();
  }

  private static void markRegionGranted(PlayerSkillLine skillLine, String adaptationName, boolean regionGranted) {
    PlayerAdaptation stored = skillLine.getAdaptation(adaptationName);
    if (stored == null) {
      return;
    }
    stored.setRegionGranted(regionGranted);
  }

  private static void storeRefundReceipts(
      PlayerSkillLine skillLine,
      String adaptationName,
      Adaptation<?> adaptation,
      int currentLevel,
      int targetLevel,
      double moneyPerKnowledge,
      double refundPercent
  ) {
    for (int level = currentLevel + 1; level <= targetLevel; level++) {
      double paidForLevel = adaptation.getCostFor(level) * moneyPerKnowledge;
      double refundable = paidForLevel * refundPercent;
      if (refundable <= 0D) {
        continue;
      }
      skillLine.getStorage().put(receiptKey(adaptationName, level), refundable);
    }
  }

  private static double refundReceiptAmount(
      PlayerSkillLine skillLine,
      String adaptationName,
      int targetLevel,
      int currentLevel
  ) {
    double refund = 0D;
    for (int level = Math.max(0, targetLevel) + 1; level <= currentLevel; level++) {
      refund += positiveFinite(storedDouble(skillLine, receiptKey(adaptationName, level)));
    }
    return refund;
  }

  private static void refundOrQueue(PlayerRef player, PlayerSkillLine skillLine, double amount, String adaptationName) {
    if (amount <= 0D) {
      return;
    }
    LearningEconomyPort economy = currentEconomy();
    if (economy != null && player != null && economy.deposit(
        player.uuid(),
        amount,
        "Adapt unlearning refund for " + adaptationName + " and " + player.uuid()
    )) {
      return;
    }
    double pending = pendingRefund(skillLine);
    skillLine.getStorage().put(PENDING_REFUND_KEY, pending + amount);
  }

  private static void settlePendingRefund(PlayerRef player, PlayerSkillLine skillLine) {
    double pending = pendingRefund(skillLine);
    if (pending <= 0D) {
      return;
    }
    LearningEconomyPort economy = currentEconomy();
    if (economy != null && economy.isAvailable() && economy.deposit(
        player.uuid(),
        pending,
        "Adapt pending learning refund for " + player.uuid()
    )) {
      skillLine.getStorage().remove(PENDING_REFUND_KEY);
    }
  }

  private static double pendingRefund(PlayerSkillLine skillLine) {
    return positiveFinite(storedDouble(skillLine, PENDING_REFUND_KEY));
  }

  private static double storedDouble(PlayerSkillLine skillLine, String key) {
    Object stored = skillLine.getStorage().get(key);
    if (stored instanceof Number number) {
      return number.doubleValue();
    }
    if (stored instanceof String string) {
      try {
        return Double.parseDouble(string);
      } catch (NumberFormatException ignored) {
        skillLine.getStorage().remove(key);
        AdaptLog.warn("Removed invalid Vault learning transaction value for " + key + ": " + string);
        return 0D;
      }
    }
    return 0D;
  }

  private static LearningEconomyPort availableEconomy() {
    LearningEconomyPort economy = currentEconomy();
    if (economy != null && economy.isAvailable()) {
      MISSING_PROVIDER_WARNED.set(false);
      return economy;
    }
    if (MISSING_PROVIDER_WARNED.compareAndSet(false, true)) {
      AdaptLog.warn("Vault learning prices are enabled, but Vault has no active economy provider; Knowledge-only learning remains available.");
    }
    return null;
  }

  private static LearningEconomyPort currentEconomy() {
    LearningEconomyPort economy = AdaptPorts.get(LearningEconomyPort.class, LearningEconomyPort.NONE);
    return economy.isPresent() ? economy : null;
  }

  private static double activeMoneyPerKnowledge() {
    AdaptConfig.LearningEconomy config = AdaptConfig.get().getLearningEconomy();
    if (config == null || !config.isEnabled()) {
      return 0D;
    }
    return positiveFinite(config.getMoneyPerKnowledge());
  }

  private static double activeRefundPercent() {
    AdaptConfig.LearningEconomy config = AdaptConfig.get().getLearningEconomy();
    if (config == null) {
      return 0D;
    }
    return Math.min(100D, positiveFinite(config.getRefundPercent())) / 100D;
  }

  private static double positiveFinite(double value) {
    return Double.isFinite(value) && value > 0D ? value : 0D;
  }

  private static String receiptKey(String adaptationName, int level) {
    return REFUND_RECEIPT_PREFIX + adaptationName + "-level-" + level;
  }

  private static void refundCharge(
      LearningEconomyPort.Charge charge,
      PlayerRef player,
      PlayerSkillLine skillLine,
      String adaptationName
  ) {
    if (charge != null && !charge.refund()) {
      refundOrQueue(player, skillLine, charge.amount(), adaptationName + " learning rollback");
    }
  }

  public enum Result {
    LEARNED,
    UNLEARNED,
    NO_CHANGE,
    SKILL_LINE_UNAVAILABLE,
    INSUFFICIENT_POWER,
    INSUFFICIENT_KNOWLEDGE,
    INSUFFICIENT_FUNDS,
    ECONOMY_UNAVAILABLE,
    ECONOMY_FAILED,
    PERMANENT,
    REQUIREMENTS_MISSING,
    REQUIRED_BY_DEPENDENTS,
    CANCELLED
  }
}
