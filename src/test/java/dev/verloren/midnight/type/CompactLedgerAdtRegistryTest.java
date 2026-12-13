package dev.verloren.midnight.type;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

/**
 * Unit tests for {@link CompactLedgerAdtRegistry} verifying method return typing,
 * generic substitution across nested ADTs, constructor allowance metadata, and safe
 * {@link CompactPrimitiveType#UNKNOWN} fallback for unknown or user-defined receivers.
 */
public class CompactLedgerAdtRegistryTest {

  @Test
  public void testMapMemberAndNestedLookupSubstitution() {
    CompactType innerMap = new CompactParameterizedType("Map", List.of(
        new CompactPrimitiveType("Identifier"),
        CompactPrimitiveType.BOOLEAN
    ));
    CompactType outerMap = new CompactParameterizedType("Map", List.of(
        new CompactParameterizedType("Bytes", List.of(new CompactNumericLiteralType("32"))),
        innerMap
    ));

    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(outerMap, "member").name());
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(outerMap, "isEmpty").name());
    assertEquals("Uint<64>", CompactLedgerAdtRegistry.resolveReturnType(outerMap, "size").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(outerMap, "insert").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(outerMap, "remove").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(outerMap, "insertDefault").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(outerMap, "resetToDefault").name());

    CompactType lookupResult = CompactLedgerAdtRegistry.resolveReturnType(outerMap, "lookup");
    assertTrue("Nested Map lookup should return parameterized Map", lookupResult instanceof CompactParameterizedType);
    assertEquals("Map<Identifier, Boolean>", lookupResult.name());

    // Chained calls on nested lookup result
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(lookupResult, "member").name());
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(lookupResult, "lookup").name());
  }

  @Test
  public void testOtherAdtsAndKernelSignatures() {
    CompactType setType = new CompactParameterizedType("Set", List.of(CompactPrimitiveType.FIELD));
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(setType, "member").name());
    assertEquals("Uint<64>", CompactLedgerAdtRegistry.resolveReturnType(setType, "size").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(setType, "insert").name());

    CompactType counterType = new CompactPrimitiveType("Counter");
    assertEquals("Uint<64>", CompactLedgerAdtRegistry.resolveReturnType(counterType, "read").name());
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(counterType, "lessThan").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(counterType, "increment").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(counterType, "decrement").name());

    CompactType cellType = new CompactParameterizedType("Cell", List.of(CompactUintType.ofBits(32)));
    assertEquals("Uint<32>", CompactLedgerAdtRegistry.resolveReturnType(cellType, "read").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(cellType, "write").name());

    CompactType listType = new CompactParameterizedType("List", List.of(CompactPrimitiveType.FIELD));
    assertEquals("Maybe<Field>", CompactLedgerAdtRegistry.resolveReturnType(listType, "head").name());
    assertEquals("Uint<64>", CompactLedgerAdtRegistry.resolveReturnType(listType, "length").name());
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(listType, "isEmpty").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(listType, "pushFront").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(listType, "popFront").name());

    CompactType merkleTree = new CompactParameterizedType("MerkleTree", List.of(
        new CompactNumericLiteralType("20"),
        new CompactParameterizedType("Bytes", List.of(new CompactNumericLiteralType("32")))
    ));
    CompactType historicTree = new CompactParameterizedType("HistoricMerkleTree", List.of(
        new CompactNumericLiteralType("20"),
        new CompactParameterizedType("Bytes", List.of(new CompactNumericLiteralType("32")))
    ));
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(merkleTree, "isFull").name());
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(merkleTree, "checkRoot").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(merkleTree, "insert").name());
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(historicTree, "checkRoot").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(historicTree, "resetHistory").name());

    CompactType kernelType = new CompactPrimitiveType("Kernel");
    assertEquals("Maybe<PublicAddress>", CompactLedgerAdtRegistry.resolveReturnType(kernelType, "caller").name());
    assertEquals("ContractAddress", CompactLedgerAdtRegistry.resolveReturnType(kernelType, "self").name());
    assertEquals("Uint<128>", CompactLedgerAdtRegistry.resolveReturnType(kernelType, "balance").name());
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(kernelType, "balanceLessThan").name());
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(kernelType, "blockTimeGreaterThan").name());
    assertEquals("Void", CompactLedgerAdtRegistry.resolveReturnType(kernelType, "mintShielded").name());

    CompactLedgerAdtRegistry.AdtMethodSignature selfSig = CompactLedgerAdtRegistry.findMethod(kernelType, "self");
    CompactLedgerAdtRegistry.AdtMethodSignature callerSig = CompactLedgerAdtRegistry.findMethod(kernelType, "caller");
    assertNotNull(selfSig);
    assertNotNull(callerSig);
    assertFalse("Kernel.self must be forbidden in constructor", selfSig.allowedInConstructor());
    assertTrue("Kernel.caller must be allowed in constructor", callerSig.allowedInConstructor());
  }

  @Test
  public void testUnknownReceiverOrMethodAndUserDefinedMirrorNotIntercepted() {
    CompactType userResult = new CompactParameterizedType("Result", List.of(
        CompactPrimitiveType.FIELD,
        CompactPrimitiveType.BOOLEAN
    ));
    assertEquals(CompactPrimitiveType.UNKNOWN, CompactLedgerAdtRegistry.resolveReturnType(userResult, "member"));
    assertTrue(CompactLedgerAdtRegistry.getMethodsForType(userResult).isEmpty());

    CompactType mapType = new CompactParameterizedType("Map", List.of(
        CompactPrimitiveType.FIELD,
        CompactPrimitiveType.BOOLEAN
    ));
    assertEquals(CompactPrimitiveType.UNKNOWN, CompactLedgerAdtRegistry.resolveReturnType(mapType, "nonExistent"));
    assertEquals(CompactPrimitiveType.UNKNOWN, CompactLedgerAdtRegistry.resolveReturnType(CompactPrimitiveType.UNKNOWN, "member"));

    // Incomplete arity (Map<Bytes<32>,> with 1 arg) must return UNKNOWN instead of raw template variable "V"
    CompactType partialMap = new CompactParameterizedType("Map", List.of(
        new CompactParameterizedType("Bytes", List.of(new CompactNumericLiteralType("32")))
    ));
    assertEquals(CompactPrimitiveType.UNKNOWN, CompactLedgerAdtRegistry.resolveReturnType(partialMap, "lookup"));

    // CompactPrimitiveType carrying parameterized signature (e.g. from member/index expression)
    CompactType primitiveMap = new CompactPrimitiveType("Map<Bytes<32>, Boolean>");
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(primitiveMap, "member").name());
    assertEquals("Boolean", CompactLedgerAdtRegistry.resolveReturnType(primitiveMap, "lookup").name());
  }
}
