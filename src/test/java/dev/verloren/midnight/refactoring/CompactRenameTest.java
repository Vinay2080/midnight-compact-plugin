package dev.verloren.midnight.refactoring;



import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import dev.verloren.midnight.CompactFileType;
import dev.verloren.midnight.CompactLanguage;
import dev.verloren.midnight.parser.CompactParserDefinition;



public class CompactRenameTest extends BasePlatformTestCase {

  @Override
  protected void setUp() throws Exception {
    super.setUp();
    com.intellij.lang.LanguageParserDefinitions.INSTANCE.addExplicitExtension(
            CompactLanguage.INSTANCE,
            new CompactParserDefinition()
    );
    com.intellij.lang.findUsages.LanguageFindUsages.INSTANCE.addExplicitExtension(
            CompactLanguage.INSTANCE,
            new dev.verloren.midnight.findUsages.CompactFindUsagesProvider()
    );
  }

  public void testRenameCircuitDeclaration() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    circuit m<caret>int() {}
                    circuit caller() {
                      mint();
                    }
                    """
    );
    myFixture.renameElementAtCaret("mintCoins");
    myFixture.checkResult(
            """
                    circuit mintCoins() {}
                    circuit caller() {
                      mintCoins();
                    }
                    """
    );
  }

  public void testRenameParameter() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    circuit mint(a<caret>mount: Uint<32>) {
                      const total = amount;
                    }
                    """
    );
    myFixture.renameElementAtCaret("quantity");
    myFixture.checkResult(
            """
                    circuit mint(quantity: Uint<32>) {
                      const total = quantity;
                    }
                    """
    );
  }

  public void testRenameLocalConst() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    circuit test() {
                      const o<caret>ldVar = 10;
                      const copy = oldVar;
                    }
                    """
    );
    myFixture.renameElementAtCaret("newVar");
    myFixture.checkResult(
            """
                    circuit test() {
                      const newVar = 10;
                      const copy = newVar;
                    }
                    """
    );
  }

  public void testRenameStruct() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    struct P<caret>oint { x: Field, y: Field }
                    circuit draw(p: Point) {
                      const p2 = Point { x: 0, y: 0 };
                    }
                    """
    );
    myFixture.renameElementAtCaret("Vector2D");
    myFixture.checkResult(
            """
                    struct Vector2D { x: Field, y: Field }
                    circuit draw(p: Vector2D) {
                      const p2 = Vector2D { x: 0, y: 0 };
                    }
                    """
    );
  }

  public void testRenameTypeAlias() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    type A<caret>mount = Uint<32>;
                    circuit transfer(a: Amount) {}
                    """
    );
    myFixture.renameElementAtCaret("Balance");
    myFixture.checkResult(
            """
                    type Balance = Uint<32>;
                    circuit transfer(a: Balance) {}
                    """
    );
  }

  public void testRenameImportAlias() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    module Utils {
                      export const MAX = 100;
                    }
                    import { MAX as L<caret>IMIT } from Utils;
                    circuit check() {
                      const cap = LIMIT;
                    }
                    """
    );
    myFixture.renameElementAtCaret("BOUND");
    myFixture.checkResult(
            """
                    module Utils {
                      export const MAX = 100;
                    }
                    import { MAX as BOUND } from Utils;
                    circuit check() {
                      const cap = BOUND;
                    }
                    """
    );
  }

  public void testNamesValidatorKeywordsAndIdentifiers() {
    CompactNamesValidator validator = new CompactNamesValidator();

    assertTrue("circuit should be keyword", validator.isKeyword("circuit", getProject()));
    assertTrue("const should be keyword", validator.isKeyword("const", getProject()));
    assertTrue("contract should be keyword", validator.isKeyword("contract", getProject()));
    assertTrue("if should be keyword", validator.isKeyword("if", getProject()));
    assertFalse("foo should not be keyword", validator.isKeyword("foo", getProject()));

    assertTrue("foo should be valid identifier", validator.isIdentifier("foo", getProject()));
    assertTrue("_myVar123 should be valid identifier", validator.isIdentifier("_myVar123", getProject()));
    assertFalse("123bad should not be valid identifier", validator.isIdentifier("123bad", getProject()));
    assertFalse("circuit should not be identifier", validator.isIdentifier("circuit", getProject()));
    assertFalse("Hyphenated names should be invalid identifiers", validator.isIdentifier("my-var", getProject()));
    assertFalse("Names with spaces should be invalid identifiers", validator.isIdentifier("my var", getProject()));
  }

  public void testRenameEnumAndEnumMember() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    enum Col<caret>or { Red, Green }
                    circuit check() {
                      const c = Color.Red;
                    }
                    """
    );
    myFixture.renameElementAtCaret("PaintColor");
    myFixture.checkResult(
            """
                    enum PaintColor { Red, Green }
                    circuit check() {
                      const c = PaintColor.Red;
                    }
                    """
    );
  }

  public void testRenameEnumMember() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    enum Color { R<caret>ed, Green }
                    circuit check() {
                      const c = Color.Red;
                    }
                    """
    );
    myFixture.renameElementAtCaret("RubyRed");
    myFixture.checkResult(
            """
                    enum Color { RubyRed, Green }
                    circuit check() {
                      const c = Color.RubyRed;
                    }
                    """
    );
  }

  public void testNamesValidatorHandlesDollarUnicodeSurrogatesAndEdges() {
    CompactNamesValidator validator = new CompactNamesValidator();

    assertTrue(validator.isIdentifier("$", getProject()));
    assertTrue(validator.isIdentifier("$helper", getProject()));
    assertTrue(validator.isIdentifier("αβγ", getProject()));
    assertTrue(validator.isIdentifier("\uD835\uDC1A", getProject()));
    assertTrue(validator.isIdentifier("a\u0301", getProject()));
    assertFalse("Builtin type names should not be valid user identifiers", validator.isIdentifier("Uint", getProject()));
    assertFalse(validator.isKeyword("Uint", getProject()));

    assertFalse(validator.isIdentifier("", getProject()));
    assertFalse(validator.isIdentifier("   ", getProject()));
    assertFalse(validator.isIdentifier("٠a", getProject()));
    assertFalse(validator.isIdentifier("1.2.3", getProject()));
    assertFalse(validator.isIdentifier("\"unclosed", getProject()));
    assertFalse(validator.isIdentifier("/* block", getProject()));
    assertFalse(validator.isIdentifier("a b", getProject()));
  }

  public void testRenameToDollarAndUnicodeIdentifiers() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    circuit test() {
                      const o<caret>ldName = 10;
                      const copy = oldName;
                    }
                    """
    );
    myFixture.renameElementAtCaret("$valid_α");
    myFixture.checkResult(
            """
                    circuit test() {
                      const $valid_α = 10;
                      const copy = $valid_α;
                    }
                    """
    );
  }

  public void testRenameExternalContractCircuitUpdatesDotCalls() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    contract Token {
                      circuit bal<caret>anceOf(id: Bytes<32>): Uint<64>;
                    }
                    ledger token: Token;
                    circuit test(k: Bytes<32>): Uint<64> {
                      return token.balanceOf(k);
                    }
                    """
    );
    myFixture.renameElementAtCaret("queryBalance");
    myFixture.checkResult(
            """
                    contract Token {
                      circuit queryBalance(id: Bytes<32>): Uint<64>;
                    }
                    ledger token: Token;
                    circuit test(k: Bytes<32>): Uint<64> {
                      return token.queryBalance(k);
                    }
                    """
    );
  }

  public void testRenameLocalVariableDoesNotCorruptLedgerAdtDotCallMethod() {
    myFixture.configureByText(CompactFileType.INSTANCE,
            """
                    ledger _map: Map<Bytes<32>, Boolean>;
                    circuit test(): Uint<64> {
                      const s<caret>ize = 1;
                      const total = _map.size();
                      return total;
                    }
                    """
    );
    myFixture.renameElementAtCaret("localCount");
    myFixture.checkResult(
            """
                    ledger _map: Map<Bytes<32>, Boolean>;
                    circuit test(): Uint<64> {
                      const localCount = 1;
                      const total = _map.size();
                      return total;
                    }
                    """
    );
  }
}
