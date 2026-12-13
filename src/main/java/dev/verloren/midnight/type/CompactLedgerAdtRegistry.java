package dev.verloren.midnight.type;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Authoritative registry of built-in Compact Ledger ADT and {@code Kernel} method signatures.
 *
 * <h3>Compiler Grounding</h3>
 * <p>Method names, type parameters, return type templates, and constructor allowance flags match
 * the official Compact compiler definition in {@code compact/compiler/midnight-ledger.ss} for:
 * {@code Kernel}, {@code Cell<T>}, {@code Counter}, {@code Set<T>}, {@code Map<K, V>},
 * {@code List<T>}, {@code MerkleTree<N, T>}, and {@code HistoricMerkleTree<N, T>}.
 * JavaScript-only witness/runtime helpers ({@code iter}, {@code root}, {@code first_free},
 * {@code path_for_leaf}, {@code find_path_for_leaf}, {@code history}) are omitted from circuit
 * expression typing.</p>
 *
 * <h3>Subsystem Role &amp; Layer Direction</h3>
 * <p>Resides strictly in {@code dev.verloren.midnight.type} with zero dependencies on PSI,
 * resolution, completion, or inspection packages. Consumed by:
 * <ul>
 *   <li>{@link dev.verloren.midnight.psi.CompactCallExprImpl#getType()} for dot-method calls on ledger ADTs and {@code Kernel}.</li>
 *   <li>Completion and constructor inspections querying {@link #getMethodsForType} / {@link #findMethod}.</li>
 * </ul>
 * </p>
 *
 * <h3>Generic Substitution</h3>
 * <p>Return templates use uppercase single-letter type variables ({@code T}, {@code K}, {@code V}, {@code N})
 * so {@link CompactTypeInferenceUtil#parseType(String)} produces {@link CompactTypeVariable} instances
 * replaced via {@link CompactTypeSubstitutor}.</p>
 */
public final class CompactLedgerAdtRegistry {

  /**
   * Immutable descriptor for a circuit-callable Ledger ADT or {@code Kernel} method.
   *
   * @param name                 method identifier (e.g. {@code "member"}, {@code "lookup"}, {@code "caller"})
   * @param returnTypeExpr       Compact return type template (e.g. {@code "Boolean"}, {@code "V"}, {@code "Maybe<T>"})
   * @param allowedInConstructor {@code true} if permitted inside a contract {@code constructor}
   */
  public record AdtMethodSignature(
      @NotNull String name,
      @NotNull String returnTypeExpr,
      boolean allowedInConstructor
  ) {
  }

  private record AdtDescriptor(
      @NotNull List<String> typeParams,
      @NotNull List<AdtMethodSignature> methods
  ) {
  }

  private static final Map<String, AdtDescriptor> REGISTRY = buildRegistry();

  private CompactLedgerAdtRegistry() {
  }

  /**
   * Returns {@code true} if {@code typeName} is a built-in Ledger ADT or {@code Kernel} name.
   *
   * @param typeName raw unparameterized type name (e.g. {@code "Counter"}, {@code "Kernel"}, {@code "Map"})
   * @return {@code true} when registered in {@link #REGISTRY}
   */
  public static boolean isRegisteredAdt(@NotNull String typeName) {
    String raw = typeName.contains("<") ? CompactTypeInferenceUtil.getRawTypeName(typeName) : typeName;
    return REGISTRY.containsKey(raw);
  }

  /**
   * Resolves the return {@link CompactType} for calling {@code methodName} on {@code receiverType}.
   *
   * @param receiverType semantic type of the dot-call receiver (e.g. {@code Map<Bytes<32>, Boolean>})
   * @param methodName   method identifier after {@code '.'}
   * @return specialized return {@link CompactType}, or {@link CompactPrimitiveType#UNKNOWN} if unrecognized
   */
  public static @NotNull CompactType resolveReturnType(
      @NotNull CompactType receiverType,
      @NotNull String methodName
  ) {
    CompactType normalized = normalizeReceiverType(receiverType);
    AdtDescriptor descriptor = findDescriptor(normalized);
    if (descriptor == null) {
      return CompactPrimitiveType.UNKNOWN;
    }
    AdtMethodSignature signature = findSignature(descriptor, methodName);
    if (signature == null) {
      return CompactPrimitiveType.UNKNOWN;
    }
    CompactType rawReturn = CompactTypeInferenceUtil.parseType(signature.returnTypeExpr());
    if (normalized instanceof CompactParameterizedType paramReceiver) {
      CompactTypeSubstitutor substitutor = buildSubstitutor(descriptor, paramReceiver.typeArguments());
      return substitutor.substitute(rawReturn);
    }
    return rawReturn;
  }

  /**
   * Returns all registered circuit-callable method signatures for the given receiver type.
   *
   * @param receiverType semantic type of the receiver
   * @return immutable list of method signatures, or an empty list if not a Ledger ADT / {@code Kernel}
   */
  public static @NotNull List<AdtMethodSignature> getMethodsForType(@NotNull CompactType receiverType) {
    AdtDescriptor descriptor = findDescriptor(normalizeReceiverType(receiverType));
    return descriptor != null ? descriptor.methods() : List.of();
  }

  /**
   * Finds the metadata signature for a single method on a Ledger ADT or {@code Kernel} receiver.
   *
   * @param receiverType semantic type of the receiver
   * @param methodName   method identifier
   * @return matching {@link AdtMethodSignature}, or {@code null} if absent
   */
  public static @Nullable AdtMethodSignature findMethod(
      @NotNull CompactType receiverType,
      @NotNull String methodName
  ) {
    AdtDescriptor descriptor = findDescriptor(normalizeReceiverType(receiverType));
    return descriptor != null ? findSignature(descriptor, methodName) : null;
  }

  private static @NotNull CompactType normalizeReceiverType(@NotNull CompactType receiverType) {
    if (receiverType instanceof CompactPrimitiveType(String name) && name != null && name.contains("<")) {
      return CompactTypeInferenceUtil.parseType(name);
    }
    return receiverType;
  }

  private static @Nullable AdtDescriptor findDescriptor(@NotNull CompactType receiverType) {
    String rawName = switch (receiverType) {
      case CompactParameterizedType param -> param.rawName();
      case CompactPrimitiveType(String name) -> name;
      default -> null;
    };
    return rawName != null ? REGISTRY.get(rawName) : null;
  }

  private static @Nullable AdtMethodSignature findSignature(
      @NotNull AdtDescriptor descriptor,
      @NotNull String methodName
  ) {
    for (AdtMethodSignature sig : descriptor.methods()) {
      if (sig.name().equals(methodName)) {
        return sig;
      }
    }
    return null;
  }

  private static @NotNull CompactTypeSubstitutor buildSubstitutor(
      @NotNull AdtDescriptor descriptor,
      @NotNull List<CompactType> typeArgs
  ) {
    if (descriptor.typeParams().isEmpty()) {
      return CompactTypeSubstitutor.empty();
    }
    Map<String, CompactType> mappings = new LinkedHashMap<>();
    for (int i = 0; i < descriptor.typeParams().size(); i++) {
      CompactType replacement = i < typeArgs.size() ? typeArgs.get(i) : CompactPrimitiveType.UNKNOWN;
      mappings.put(descriptor.typeParams().get(i), replacement);
    }
    return CompactTypeSubstitutor.create(mappings);
  }

  private static Map<String, AdtDescriptor> buildRegistry() {
    Map<String, AdtDescriptor> map = new LinkedHashMap<>();
    map.put("Kernel", kernelDescriptor());
    map.put("Cell", cellDescriptor());
    map.put("Counter", counterDescriptor());
    map.put("Set", setDescriptor());
    map.put("Map", mapDescriptor());
    map.put("List", listDescriptor());
    map.put("MerkleTree", merkleTreeDescriptor(false));
    map.put("HistoricMerkleTree", merkleTreeDescriptor(true));
    return Map.copyOf(map);
  }

  private static AdtDescriptor kernelDescriptor() {
    return new AdtDescriptor(List.of(), List.of(
        new AdtMethodSignature("claimZswapNullifier", "Void", false),
        new AdtMethodSignature("claimZswapCoinSpend", "Void", false),
        new AdtMethodSignature("claimZswapCoinReceive", "Void", false),
        new AdtMethodSignature("claimContractCall", "Void", false),
        new AdtMethodSignature("checkpoint", "Void", false),
        new AdtMethodSignature("mintShielded", "Void", false),
        new AdtMethodSignature("self", "ContractAddress", false),
        new AdtMethodSignature("caller", "Maybe<PublicAddress>", true),
        new AdtMethodSignature("mintUnshielded", "Void", false),
        new AdtMethodSignature("claimUnshieldedCoinSpend", "Void", false),
        new AdtMethodSignature("incUnshieldedOutputs", "Void", false),
        new AdtMethodSignature("incUnshieldedInputs", "Void", false),
        new AdtMethodSignature("balance", "Uint<128>", true),
        new AdtMethodSignature("balanceLessThan", "Boolean", true),
        new AdtMethodSignature("balanceGreaterThan", "Boolean", true),
        new AdtMethodSignature("blockTimeLessThan", "Boolean", false),
        new AdtMethodSignature("blockTimeGreaterThan", "Boolean", false)
    ));
  }

  private static AdtDescriptor cellDescriptor() {
    return new AdtDescriptor(List.of("T"), List.of(
        new AdtMethodSignature("read", "T", true),
        new AdtMethodSignature("write", "Void", true),
        new AdtMethodSignature("resetToDefault", "Void", true),
        new AdtMethodSignature("writeCoin", "Void", true)
    ));
  }

  private static AdtDescriptor counterDescriptor() {
    return new AdtDescriptor(List.of(), List.of(
        new AdtMethodSignature("read", "Uint<64>", true),
        new AdtMethodSignature("lessThan", "Boolean", true),
        new AdtMethodSignature("increment", "Void", true),
        new AdtMethodSignature("decrement", "Void", true),
        new AdtMethodSignature("resetToDefault", "Void", true)
    ));
  }

  private static AdtDescriptor setDescriptor() {
    return new AdtDescriptor(List.of("T"), List.of(
        new AdtMethodSignature("resetToDefault", "Void", true),
        new AdtMethodSignature("isEmpty", "Boolean", true),
        new AdtMethodSignature("size", "Uint<64>", true),
        new AdtMethodSignature("member", "Boolean", true),
        new AdtMethodSignature("insert", "Void", true),
        new AdtMethodSignature("remove", "Void", true),
        new AdtMethodSignature("insertCoin", "Void", true)
    ));
  }

  private static AdtDescriptor mapDescriptor() {
    return new AdtDescriptor(List.of("K", "V"), List.of(
        new AdtMethodSignature("resetToDefault", "Void", true),
        new AdtMethodSignature("isEmpty", "Boolean", true),
        new AdtMethodSignature("size", "Uint<64>", true),
        new AdtMethodSignature("member", "Boolean", true),
        new AdtMethodSignature("lookup", "V", true),
        new AdtMethodSignature("insert", "Void", true),
        new AdtMethodSignature("insertDefault", "Void", true),
        new AdtMethodSignature("remove", "Void", true),
        new AdtMethodSignature("insertCoin", "Void", true)
    ));
  }

  private static AdtDescriptor listDescriptor() {
    return new AdtDescriptor(List.of("T"), List.of(
        new AdtMethodSignature("resetToDefault", "Void", true),
        new AdtMethodSignature("isEmpty", "Boolean", true),
        new AdtMethodSignature("length", "Uint<64>", true),
        new AdtMethodSignature("head", "Maybe<T>", true),
        new AdtMethodSignature("popFront", "Void", true),
        new AdtMethodSignature("pushFront", "Void", true),
        new AdtMethodSignature("pushFrontCoin", "Void", true)
    ));
  }

  private static AdtDescriptor merkleTreeDescriptor(boolean historic) {
    List<AdtMethodSignature> methods = new ArrayList<>(List.of(
        new AdtMethodSignature("resetToDefault", "Void", true),
        new AdtMethodSignature("isFull", "Boolean", true),
        new AdtMethodSignature("checkRoot", "Boolean", true),
        new AdtMethodSignature("insert", "Void", true),
        new AdtMethodSignature("insertIndex", "Void", true),
        new AdtMethodSignature("insertHash", "Void", true),
        new AdtMethodSignature("insertHashIndex", "Void", true),
        new AdtMethodSignature("insertIndexDefault", "Void", true)
    ));
    if (historic) {
      methods.add(new AdtMethodSignature("resetHistory", "Void", true));
    }
    return new AdtDescriptor(List.of("N", "T"), List.copyOf(methods));
  }
}
