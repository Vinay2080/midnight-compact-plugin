package dev.verloren.midnight.type;

import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import dev.verloren.midnight.CompactFileType;
import dev.verloren.midnight.psi.CompactCallExprImpl;
import dev.verloren.midnight.psi.CompactExpression;
import dev.verloren.midnight.psi.CompactExternalCircuit;
import dev.verloren.midnight.psi.CompactStructFieldImpl;

import java.util.List;

public class CompactTypeInferenceTest extends BasePlatformTestCase {

  @Override
  protected void setUp() throws Exception {
    super.setUp();
    com.intellij.lang.LanguageParserDefinitions.INSTANCE.addExplicitExtension(
            dev.verloren.midnight.CompactLanguage.INSTANCE,
            new dev.verloren.midnight.parser.CompactParserDefinition()
    );
  }

  public void testLiteralTypes() {
    assertExpressionType("true", "Boolean");
    assertExpressionType("false", "Boolean");
    assertExpressionType("42", "Field");
    assertExpressionType("0x123", "Field");
  }

  private void assertExpressionType(String code, String expectedType) {
    myFixture.configureByText(CompactFileType.INSTANCE, "circuit test() { const x = <caret>" + code + "; }");
    CompactExpression expr = getExpressionAtCaret();
    assertEquals(expectedType, expr.getType().name());
  }

  private CompactExpression getExpressionAtCaret() {
    int offset = myFixture.getCaretOffset();
    com.intellij.psi.PsiElement element = myFixture.getFile().findElementAt(offset);
    CompactExpression expression = null;
    while (element != null && !(element instanceof CompactExpression)) {
      element = element.getParent();
    }
    while (element != null) {
      expression = (CompactExpression) element;
      com.intellij.psi.PsiElement parent = element.getParent();
      if (!(parent instanceof CompactExpression)) {
        break;
      }
      element = parent;
    }
    assertNotNull("Expression not found at caret", expression);
    return expression;
  }

  public void testBinaryExpressionTypes() {
    assertExpressionType("true && false", "Boolean");
    assertExpressionType("1 + 2", "Field");
    assertExpressionType("1 == 1", "Boolean");
    assertExpressionType("1 < 2", "Boolean");
  }

  public void testUnaryExpressionTypes() {
    assertExpressionType("!true", "Boolean");
    assertExpressionType("-1", "Field");
  }

  public void testReferenceTypes() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    circuit test(amount: Uint<32>) {
                      const val = <caret>amount;
                    }
                    """
    );
    CompactExpression expr = getExpressionAtCaret();
    assertEquals("Uint<32>", expr.getType().name());
  }

  public void testConstBindingTypeInference() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    circuit test() {
                      const val = 42;
                      const x = <caret>val;
                    }
                    """
    );
    CompactExpression expr = getExpressionAtCaret();
    assertEquals("Field", expr.getType().name());
  }

  public void testStructFieldTypeInference() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    struct Point { x: Field, y: Boolean }
                    circuit test(p: Point) {
                      const val = p.<caret>y;
                    }
                    """
    );
    CompactStructFieldImpl field = com.intellij.psi.util.PsiTreeUtil.findChildrenOfType(myFixture.getFile(), CompactStructFieldImpl.class)
            .stream()
            .filter(candidate -> "y".equals(candidate.getName()))
            .findFirst()
            .orElse(null);
    assertNotNull("Struct field 'y' should be parsed as a typed PSI field", field);
    assertEquals("Boolean", field.getType().name());
    CompactExpression expr = getExpressionAtCaret();
    assertEquals("Boolean", expr.getType().name());
  }

  public void testCastExpressionTypes() {
    assertExpressionType("10 as Uint<64>", "Uint<64>");
  }

  public void testStringLiteralTypes() {
    assertExpressionType("\"hello\"", "Bytes");
  }

  public void testNestedArithmeticBinaryExpressionTypes() {
    assertExpressionType("1 + 2 * 3", "Field");
  }

  public void testNestedLogicalBinaryExpressionTypes() {
    assertExpressionType("(true || false) && true", "Boolean");
  }

  public void testStructLiteralTypeInference() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    struct Point { x: Field, y: Boolean }
                    circuit test() {
                      const p = <caret>Point { x: 0, y: true };
                    }
                    """
    );
    CompactExpression expr = getExpressionAtCaret();
    assertEquals("Point", expr.getType().name());
  }

  public void testUnresolvedReferenceTypeFallback() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    circuit test() {
                      const x = <caret>nonExistentVar;
                    }
                    """
    );
    CompactExpression expr = getExpressionAtCaret();
    assertEquals("Unknown", expr.getType().name());
  }

  public void testUintArithmeticTypeInference() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    circuit test(x: Uint<8>) {
                      const val = <caret>x + 1;
                    }
                    """
    );
    assertEquals("Uint<8>", getExpressionAtCaret().getType().name());

    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    circuit test(x: Uint<8>) {
                      const val = <caret>1 + x;
                    }
                    """
    );
    assertEquals("Uint<8>", getExpressionAtCaret().getType().name());
  }

  public void testUintComparisonTypeInference() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    circuit test(x: Uint<8>) {
                      const val = <caret>x > 0;
                    }
                    """
    );
    assertEquals("Boolean", getExpressionAtCaret().getType().name());

    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    circuit test(x: Uint<8>) {
                      const val = <caret>x <= 20;
                    }
                    """
    );
    assertEquals("Boolean", getExpressionAtCaret().getType().name());
  }

  public void testHexAndBinaryLiteralInference() {
    assertExpressionType("0xFF", "Field");
    assertExpressionType("0b1010", "Field");
    assertExpressionType("0o77", "Field");
  }

  public void testLedgerMapDotMethodAndChainedCallTypeInference() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    ledger _adminRoles: Map<Bytes<32>, Bytes<32>>;
                    ledger _operatorRoles: Map<Bytes<32>, Map<Boolean, Uint<8>>>;
                    circuit test(id: Bytes<32>, flag: Boolean): [] {
                      const a = _adminRoles.member(id);
                      const b = _operatorRoles.lookup(id);
                      const c = _operatorRoles.lookup(id).member(flag);
                      const d = _operatorRoles.lookup(id).lookup(flag);
                    }
                    """
    );
    List<CompactCallExprImpl> calls = List.copyOf(PsiTreeUtil.findChildrenOfType(myFixture.getFile(), CompactCallExprImpl.class));
    CompactCallExprImpl adminMember = calls.stream().filter(c -> c.getText().equals("_adminRoles.member(id)")).findFirst().orElseThrow();
    CompactCallExprImpl opLookup = calls.stream().filter(c -> c.getText().equals("_operatorRoles.lookup(id)")).findFirst().orElseThrow();
    CompactCallExprImpl nestedMember = calls.stream().filter(c -> c.getText().endsWith(".member(flag)")).findFirst().orElseThrow();
    CompactCallExprImpl nestedLookup = calls.stream().filter(c -> c.getText().endsWith(".lookup(flag)")).findFirst().orElseThrow();
    assertEquals("Boolean", adminMember.getType().name());
    assertEquals("Map<Boolean, Uint<8>>", opLookup.getType().name());
    assertEquals("Boolean", nestedMember.getType().name());
    assertEquals("Uint<8>", nestedLookup.getType().name());
    assertNull("Ledger ADT dot-call callee reference must not resolve to receiver ledger variable",
        nestedMember.resolveCallee());
  }

  public void testCounterAndKernelDotCallTypeInference() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    ledger kernel: Kernel;
                    ledger _counter: Counter;
                    circuit test(): [] {
                      const r = _counter.read();
                      _counter.increment(1);
                      const c = kernel.caller();
                    }
                    """
    );
    List<CompactCallExprImpl> calls = List.copyOf(PsiTreeUtil.findChildrenOfType(myFixture.getFile(), CompactCallExprImpl.class));
    CompactCallExprImpl readCall = calls.stream().filter(c -> c.getText().contains(".read")).findFirst().orElseThrow();
    CompactCallExprImpl incCall = calls.stream().filter(c -> c.getText().contains(".increment")).findFirst().orElseThrow();
    CompactCallExprImpl callerCall = calls.stream().filter(c -> c.getText().contains(".caller")).findFirst().orElseThrow();
    assertEquals("Uint<64>", readCall.getType().name());
    assertEquals("Void", incCall.getType().name());
    assertEquals("Maybe<PublicAddress>", callerCall.getType().name());
  }

  public void testExternalContractDotCallAndCalleeResolution() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    contract Token {
                      circuit balanceOf(id: Bytes<32>): Uint<64>;
                    }
                    ledger token: Token;
                    circuit test(k: Bytes<32>): [] {
                      const b = token.balanceOf(k);
                    }
                    """
    );
    CompactCallExprImpl call = PsiTreeUtil.findChildOfType(myFixture.getFile(), CompactCallExprImpl.class);
    assertNotNull(call);
    assertEquals("Uint<64>", call.getType().name());
    assertInstanceOf(call.resolveCallee(), CompactExternalCircuit.class);
    assertEquals("balanceOf", ((CompactExternalCircuit) call.resolveCallee()).getName());
  }

  public void testTypeAliasLedgerAndUserDefinedMirrorStructCalls() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    type RoleMap = Map<Bytes<32>, Boolean>;
                    ledger roles: RoleMap;
                    struct Result<TVal, TErr> {
                      ok: Boolean,
                      val: TVal,
                      err: TErr
                    }
                    circuit makeResult<A, B>(a: A, b: B): Result<A, B> {
                      return Result<A, B> { ok: true, val: a, err: b };
                    }
                    circuit test(k: Bytes<32>): [] {
                      const has = roles.member(k);
                      const res = makeResult<Field, Uint<8>>(1, 2);
                      const errVal = res.err;
                    }
                    """
    );
    CompactCallExprImpl rolesCall = PsiTreeUtil.findChildrenOfType(myFixture.getFile(), CompactCallExprImpl.class)
        .stream()
        .filter(c -> c.getText().startsWith("roles.member"))
        .findFirst()
        .orElseThrow();
    assertEquals("Boolean", rolesCall.getType().name());

    CompactCallExprImpl makeResCall = PsiTreeUtil.findChildrenOfType(myFixture.getFile(), CompactCallExprImpl.class)
        .stream()
        .filter(c -> c.getText().startsWith("makeResult"))
        .findFirst()
        .orElseThrow();
    assertEquals("Result<Field, Uint<8>>", makeResCall.getType().name());

    // Verify errVal field access on generic mirror struct
    myFixture.configureByText(CompactFileType.INSTANCE,
        """
            struct Result<TVal, TErr> {
              ok: Boolean,
              val: TVal,
              err: TErr
            }
            circuit makeResult<A, B>(a: A, b: B): Result<A, B> {
              return Result<A, B> { ok: true, val: a, err: b };
            }
            circuit test(): [] {
              const errVal = makeResult<Field, Uint<8>>(1, 2).<caret>err;
            }
            """);
    assertEquals("Uint<8>", getExpressionAtCaret().getType().name());
  }

  public void testAliasedAndPrefixedExternalContractDotCalls() {
    myFixture.addFileToProject("TokenContract.compact", """
        module TokenContract {
          export contract Token {
            circuit balanceOf(id: Bytes<32>): Uint<64>;
          }
        }
        """);
    myFixture.configureByText("Caller.compact", """
        import { Token as MyToken } from "./TokenContract";
        import "./TokenContract" prefix T_;
        ledger t1: MyToken;
        ledger t2: T_Token;
        circuit test(k: Bytes<32>): [] {
          const a = t1.balanceOf(k);
          const b = t2.balanceOf(k);
        }
        """);
    List<CompactCallExprImpl> calls = List.copyOf(PsiTreeUtil.findChildrenOfType(myFixture.getFile(), CompactCallExprImpl.class));
    CompactCallExprImpl aCall = calls.stream().filter(c -> c.getText().startsWith("t1.")).findFirst().orElseThrow();
    CompactCallExprImpl bCall = calls.stream().filter(c -> c.getText().startsWith("t2.")).findFirst().orElseThrow();
    assertEquals("Uint<64>", aCall.getType().name());
    assertEquals("Uint<64>", bCall.getType().name());
    assertInstanceOf(aCall.resolveCallee(), CompactExternalCircuit.class);
    assertInstanceOf(bCall.resolveCallee(), CompactExternalCircuit.class);
  }
}
