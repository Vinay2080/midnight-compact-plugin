package dev.verloren.midnight.type;

import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import dev.verloren.midnight.CompactFileType;
import dev.verloren.midnight.psi.CompactExternalCircuit;
import dev.verloren.midnight.psi.CompactLedgerDeclarationImpl;
import dev.verloren.midnight.psi.CompactStructDefinitionImpl;
import dev.verloren.midnight.psi.CompactTypeReferenceImpl;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertNotEquals;

/**
 * Multi-tier unit and mirror test suite for the first-class sealed {@link CompactType} hierarchy,
 * {@link CompactTypeVariable}, {@link CompactTypeSubstitutor}, and type inference utilities.
 */
public class CompactTypeHierarchyTest extends BasePlatformTestCase {

  @Override
  protected void setUp() throws Exception {
    super.setUp();
    com.intellij.lang.LanguageParserDefinitions.INSTANCE.addExplicitExtension(
            dev.verloren.midnight.CompactLanguage.INSTANCE,
            new dev.verloren.midnight.parser.CompactParserDefinition()
    );
  }

  public void testTypeVariableCreationAndEquivalence() {
    CompactTypeVariable varT = new CompactTypeVariable("T");
    CompactTypeVariable varHashT = new CompactTypeVariable("#T");
    CompactTypeVariable varVal = new CompactTypeVariable("TVal");

    assertEquals("T", varT.name());
    assertEquals("T", varT.cleanName());
    assertEquals("#T", varHashT.name());
    assertEquals("T", varHashT.cleanName());

    // Structural equality normalizes leading # prefix
    assertEquals(varT, varHashT);
    assertEquals(varT.hashCode(), varHashT.hashCode());
      assertNotEquals(varT, varVal);

    // Type variable is assignable to any concrete type (unification)
    assertTrue(varT.isAssignableTo(CompactPrimitiveType.FIELD));
    assertTrue(varT.isAssignableTo(CompactPrimitiveType.BOOLEAN));
  }

  public void testTypeSubstitutorDirectVariableReplacement() {
    CompactTypeSubstitutor substitutor = CompactTypeSubstitutor.builder()
            .put("T", CompactPrimitiveType.FIELD)
            .put("E", CompactPrimitiveType.BOOLEAN)
            .build();

    assertFalse(substitutor.isEmpty());
    assertEquals(4, substitutor.getMappings().size()); // Normalized with and without #

    CompactType replacedT = substitutor.substitute(new CompactTypeVariable("T"));
    assertEquals(CompactPrimitiveType.FIELD, replacedT);

    CompactType replacedHashT = substitutor.substitute(new CompactTypeVariable("#T"));
    assertEquals(CompactPrimitiveType.FIELD, replacedHashT);

    CompactType replacedE = substitutor.substitute(new CompactTypeVariable("E"));
    assertEquals(CompactPrimitiveType.BOOLEAN, replacedE);

    // Unmapped variable remains intact
    CompactType unmapped = substitutor.substitute(new CompactTypeVariable("Z"));
    assertEquals(new CompactTypeVariable("Z"), unmapped);
  }

  public void testParameterizedTypeSubstitutionStdlib() {
    CompactTypeSubstitutor substitutor = CompactTypeSubstitutor.builder()
            .put("A", CompactPrimitiveType.FIELD)
            .put("B", CompactPrimitiveType.BOOLEAN)
            .build();

    CompactType eitherType = new CompactParameterizedType("Either", List.of(
            new CompactTypeVariable("A"),
            new CompactTypeVariable("B")
    ));

    CompactType substituted = substitutor.substitute(eitherType);
    assertInstanceOf(substituted, CompactParameterizedType.class);
    assertEquals("Either<Field, Boolean>", substituted.name());
  }

  public void testParameterizedTypeSubstitutionUserDefinedMirror() {
    // Mandatory Mirror Test: User-defined generic struct Result<TVal, TErr>
    CompactTypeSubstitutor substitutor = CompactTypeSubstitutor.builder()
            .put("TVal", CompactPrimitiveType.FIELD)
            .put("TErr", CompactUintType.ofBits(32))
            .build();

    CompactType resultType = new CompactParameterizedType("Result", List.of(
            new CompactTypeVariable("TVal"),
            new CompactTypeVariable("TErr")
    ));

    CompactType substituted = substitutor.substitute(resultType);
    assertInstanceOf(substituted, CompactParameterizedType.class);
    assertEquals("Result<Field, Uint<32>>", substituted.name());
  }

  public void testNestedParameterizedTypeSubstitutionMirror() {
    // Nested mirror test: Pair<A, Box<B>> -> Pair<Field, Box<Boolean>>
    CompactTypeSubstitutor substitutor = CompactTypeSubstitutor.builder()
            .put("A", CompactPrimitiveType.FIELD)
            .put("B", CompactPrimitiveType.BOOLEAN)
            .build();

    CompactType boxB = new CompactParameterizedType("Box", List.of(new CompactTypeVariable("B")));
    CompactType pairType = new CompactParameterizedType("Pair", List.of(new CompactTypeVariable("A"), boxB));

    CompactType substituted = substitutor.substitute(pairType);
    assertEquals("Pair<Field, Box<Boolean>>", substituted.name());
  }

  public void testStructTypeSubstitutionMirror() {
    CompactTypeSubstitutor substitutor = CompactTypeSubstitutor.builder()
            .put("T", CompactPrimitiveType.FIELD)
            .build();

    CompactStructType rawStruct = new CompactStructType("CustomStruct", Map.of(
            "value", new CompactTypeVariable("T"),
            "flag", CompactPrimitiveType.BOOLEAN
    ));

    CompactType substituted = substitutor.substitute(rawStruct);
    assertInstanceOf(substituted, CompactStructType.class);
    CompactStructType substStruct = (CompactStructType) substituted;
    assertEquals(CompactPrimitiveType.FIELD, substStruct.fields().get("value"));
    assertEquals(CompactPrimitiveType.BOOLEAN, substStruct.fields().get("flag"));
  }

  public void testParseTypePrimitivesAndNumericLiterals() {
    assertEquals(CompactPrimitiveType.BOOLEAN, CompactTypeInferenceUtil.parseType("Boolean"));
    assertEquals(CompactPrimitiveType.FIELD, CompactTypeInferenceUtil.parseType("Field"));
    assertEquals(CompactPrimitiveType.OPAQUE, CompactTypeInferenceUtil.parseType("Opaque"));

    CompactType numType = CompactTypeInferenceUtil.parseType("42");
    assertInstanceOf(numType, CompactNumericLiteralType.class);

    CompactType uintType = CompactTypeInferenceUtil.parseType("Uint<32>");
    assertInstanceOf(uintType, CompactUintType.class);
    assertEquals("Uint<32>", uintType.name());
  }

  public void testParseTypeVariablesAndGenerics() {
    CompactType varT = CompactTypeInferenceUtil.parseType("T");
    assertInstanceOf(varT, CompactTypeVariable.class);

    CompactType varHashT = CompactTypeInferenceUtil.parseType("#T");
    assertInstanceOf(varHashT, CompactTypeVariable.class);

    CompactType paramType = CompactTypeInferenceUtil.parseType("Either<Field, Boolean>");
    assertInstanceOf(paramType, CompactParameterizedType.class);
    assertEquals("Either<Field, Boolean>", paramType.name());

    // User-defined mirror test
    CompactType userType = CompactTypeInferenceUtil.parseType("Result<TVal, TErr>");
    assertInstanceOf(userType, CompactParameterizedType.class);
    assertEquals("Result<TVal, TErr>", userType.name());
  }

  public void testBuildSubstitutorFromPsiDeclaration() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    struct Result<TVal, TErr> {
                      value: TVal,
                      error: TErr
                    }
                    """
    );

    CompactStructDefinitionImpl structDef = PsiTreeUtil.findChildOfType(
            myFixture.getFile(),
            CompactStructDefinitionImpl.class
    );
    assertNotNull("Struct definition should be found", structDef);

    CompactTypeSubstitutor substitutor = CompactTypeInferenceUtil.buildSubstitutor(
            structDef,
            List.of(CompactPrimitiveType.FIELD, CompactPrimitiveType.BOOLEAN)
    );

    assertFalse(substitutor.isEmpty());
    assertEquals(
            CompactPrimitiveType.FIELD,
            substitutor.substitute(new CompactTypeVariable("TVal"))
    );
    assertEquals(
            CompactPrimitiveType.BOOLEAN,
            substitutor.substitute(new CompactTypeVariable("TErr"))
    );
  }

  public void testParameterizedTypeAssignabilityWithVariables() {
    CompactType concreteResult = new CompactParameterizedType("Result", List.of(
            CompactPrimitiveType.FIELD,
            CompactPrimitiveType.BOOLEAN
    ));
    CompactType genericResult = new CompactParameterizedType("Result", List.of(
            new CompactTypeVariable("TVal"),
            new CompactTypeVariable("TErr")
    ));

    // A concrete instantiation unifies with the generic signature
    assertTrue(concreteResult.isAssignableTo(genericResult));

    // Struct type with matching name is compatible
    CompactStructType structType = new CompactStructType("Result", Map.of());
    assertTrue(structType.isAssignableTo(genericResult));
  }

  public void testPrimitiveAndStructTypeVariableDistinctionMirror() {
    // Builtin primitives must not be identified as type variables
    assertFalse(CompactTypeInferenceUtil.isTypeVariable("Boolean"));
    assertFalse(CompactTypeInferenceUtil.isTypeVariable("Field"));
    assertFalse(CompactTypeInferenceUtil.isTypeVariable("Bytes"));
    assertFalse(CompactTypeInferenceUtil.isTypeVariable("Opaque"));

    // User-defined structs/nominal types must not be identified as type variables
    assertFalse(CompactTypeInferenceUtil.isTypeVariable("Token"));
    assertFalse(CompactTypeInferenceUtil.isTypeVariable("Result"));
    assertFalse(CompactTypeInferenceUtil.isTypeVariable("Coin"));

    // Valid type variables
    assertTrue(CompactTypeInferenceUtil.isTypeVariable("T"));
    assertTrue(CompactTypeInferenceUtil.isTypeVariable("#T"));
    assertTrue(CompactTypeInferenceUtil.isTypeVariable("TVal"));
    assertTrue(CompactTypeInferenceUtil.isTypeVariable("TErr"));

    // Primitive distinctness: Boolean cannot be assigned to Field
    assertFalse(CompactPrimitiveType.BOOLEAN.isAssignableTo(CompactPrimitiveType.FIELD));
    assertFalse(CompactPrimitiveType.FIELD.isAssignableTo(CompactPrimitiveType.BOOLEAN));

    // User-defined nominal struct cannot be assigned to Boolean or Field
    CompactPrimitiveType tokenType = new CompactPrimitiveType("Token");
    assertFalse(tokenType.isAssignableTo(CompactPrimitiveType.FIELD));
    assertFalse(CompactPrimitiveType.FIELD.isAssignableTo(tokenType));
  }

  public void testMultiLineParameterizedLedgerTypeNormalized() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    ledger _operatorRoles: Map<Bytes<32>,
                                                Map<Boolean, Field>>;
                    """
    );

    CompactLedgerDeclarationImpl ledger = PsiTreeUtil.findChildOfType(
            myFixture.getFile(),
            CompactLedgerDeclarationImpl.class
    );
    assertNotNull("Ledger declaration should be parsed", ledger);

    CompactType type = ledger.getType();
    assertInstanceOf(type, CompactParameterizedType.class);
    assertEquals("Map<Bytes<32>, Map<Boolean, Field>>", type.name());

    CompactParameterizedType outerMap = (CompactParameterizedType) type;
    assertEquals(2, outerMap.typeArguments().size());
    assertInstanceOf(outerMap.typeArguments().get(1), CompactParameterizedType.class);

    CompactType bytes32 = CompactTypeInferenceUtil.parseType("Bytes<32>");
    CompactType bytes64 = CompactTypeInferenceUtil.parseType("Bytes<64>");
    assertEquals("Bytes<32>", bytes32.name());
    assertEquals("Bytes<64>", bytes64.name());
    assertFalse("Bytes<32> must not be assignable to Bytes<64>", bytes32.isAssignableTo(bytes64));
  }

  public void testParameterizedTypeAliasResolutionAndMirror() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    struct Either<A, B> {
                      is_left: Boolean,
                      left: A,
                      right: B
                    }
                    struct Result<TVal, TErr> {
                      value: TVal,
                      error: TErr
                    }
                    type MyEither<A> = Either<A, Boolean>;
                    type MyResult<TVal, TErr> = Result<TVal, TErr>;
                    circuit test(a: MyEither<Field>, b: MyResult<Field, Uint<8>>): [] {}
                    """
    );

    List<CompactTypeReferenceImpl> typeRefs = List.copyOf(
            PsiTreeUtil.findChildrenOfType(myFixture.getFile(), CompactTypeReferenceImpl.class)
    );
    CompactTypeReferenceImpl eitherUsage = typeRefs.stream()
            .filter(ref -> "MyEither<Field>".equals(ref.getText()))
            .findFirst()
            .orElse(null);
    CompactTypeReferenceImpl resultUsage = typeRefs.stream()
            .filter(ref -> "MyResult<Field, Uint<8>>".equals(ref.getText()))
            .findFirst()
            .orElse(null);

    assertNotNull("MyEither<Field> reference should exist", eitherUsage);
    assertNotNull("MyResult<Field, Uint<8>> reference should exist", resultUsage);
    assertEquals("Either<Field, Boolean>", eitherUsage.getType().name());
    assertEquals("Result<Field, Uint<8>>", resultUsage.getType().name());
  }

  public void testExternalCircuitReturnType() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    contract Token {
                      circuit balanceOf(id: Bytes<32>): Uint<64>;
                      circuit reset(flag: Boolean): [];
                    }
                    """
    );

    List<CompactExternalCircuit> circuits = List.copyOf(
            PsiTreeUtil.findChildrenOfType(myFixture.getFile(), CompactExternalCircuit.class)
    );
    assertEquals(2, circuits.size());
    assertEquals("balanceOf", circuits.get(0).getName());
    assertEquals("Uint<64>", circuits.get(0).getType().name());
    assertEquals("reset", circuits.get(1).getName());
    assertEquals("Void", circuits.get(1).getType().name());
  }

  public void testUintZeroBounds() {
    CompactUintType uint0 = CompactUintType.parse("Uint<0>");
    assertNotNull(uint0);
    assertEquals(Integer.valueOf(0), uint0.bits());
    assertEquals(java.math.BigInteger.ZERO, uint0.min());
    assertEquals(java.math.BigInteger.ZERO, uint0.max());
    assertTrue(uint0.fits(java.math.BigInteger.ZERO));
    assertFalse(uint0.fits(java.math.BigInteger.ONE));
  }

  public void testCurveBaseScalarAndPointTypesResolve() {
    myFixture.configureByText(CompactFileType.INSTANCE,
        """
        circuit check(
            a: Secp256r1Base,
            b: Secp256r1Scalar,
            c: Secp256r1Point,
            d: Curve25519Base,
            e: Curve25519Scalar,
            f: Curve25519Point,
            g: JubjubPoint,
            h: Secp256k1Point
        ): [] {}
        """
    );
    List<CompactTypeReferenceImpl> refs = List.copyOf(
        PsiTreeUtil.findChildrenOfType(myFixture.getFile(), CompactTypeReferenceImpl.class));
    for (String expected : List.of("Secp256r1Base", "Secp256r1Scalar", "Secp256r1Point",
        "Curve25519Base", "Curve25519Scalar", "Curve25519Point", "JubjubPoint", "Secp256k1Point")) {
      CompactType resolved = refs.stream()
          .filter(r -> expected.equals(r.getText()))
          .findFirst()
          .orElseThrow()
          .getType();
      assertEquals(expected, resolved.name());
    }
  }
}
