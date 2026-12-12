package dev.verloren.midnight.parser;

import com.intellij.psi.tree.IElementType;

/**
 * Static registry of all composite AST node labels produced by {@link CompactParser}.
 *
 * <p><b>How it works in IntelliJ SDK:</b> During parsing, {@link com.intellij.lang.PsiBuilder}
 * places {@code mark()} / {@code done(ELEMENT_TYPE)} boxes around groups of tokens. Each constant
 * here is a flyweight {@link IElementType} label stamped onto a finished AST box, which
 * {@link dev.verloren.midnight.psi.CompactElementFactory} later wraps into a typed PSI element.</p>
 *
 * @see CompactParser
 * @see CompactExpressionParser
 * @see CompactPrimaryExpressionParser
 * @see dev.verloren.midnight.psi.CompactElementFactory
 */
public final class CompactElementTypes {

  // =========================================================
  // Top-Level Declarations
  // =========================================================

  /** Language version directive: {@code pragma language_version >= 0.14.0;} */
  public static final IElementType PRAGMA_FORM = new CompactElementType("PRAGMA_FORM");

  /** File inclusion directive: {@code include "std";} */
  public static final IElementType INCLUDE_FORM = new CompactElementType("INCLUDE_FORM");

  /** Module import statement: {@code import CompactStandardLibrary;} or {@code import { Foo } from Mod;} */
  public static final IElementType IMPORT_FORM = new CompactElementType("IMPORT_FORM");

  /** Braced import list: {@code { Foo, Bar as Baz }} inside an {@code import} form. */
  public static final IElementType IMPORT_SELECTION = new CompactElementType("IMPORT_SELECTION");

  /** Single imported symbol (with optional alias): {@code Foo} or {@code Foo as Bar}. */
  public static final IElementType IMPORT_ELEMENT = new CompactElementType("IMPORT_ELEMENT");

  /** Namespace prefix clause on an import: {@code prefix Mod::}. */
  public static final IElementType IMPORT_PREFIX = new CompactElementType("IMPORT_PREFIX");

  /** Re-export list: {@code export { Foo, Bar };}. */
  public static final IElementType EXPORT_FORM = new CompactElementType("EXPORT_FORM");

  /** Module block: {@code module Math { ... }} or {@code export module Math<T> { ... }}. */
  public static final IElementType MODULE_DEFINITION = new CompactElementType("MODULE_DEFINITION");

  /** Struct declaration: {@code struct Point { x: Field; y: Field; }}. */
  public static final IElementType STRUCT_DECLARATION = new CompactElementType("STRUCT_DECLARATION");

  /** Single field inside a struct: {@code x: Field;}. */
  public static final IElementType STRUCT_FIELD = new CompactElementType("STRUCT_FIELD");

  /** Enum declaration: {@code enum State { Open, Closed }}. */
  public static final IElementType ENUM_DECLARATION = new CompactElementType("ENUM_DECLARATION");

  /** Single variant inside an enum: {@code Open}. */
  public static final IElementType ENUM_MEMBER = new CompactElementType("ENUM_MEMBER");

  /** External contract interface: {@code contract Token { circuit balanceOf(id: Field): Uint<64>; }}. */
  public static final IElementType CONTRACT_DECLARATION = new CompactElementType("CONTRACT_DECLARATION");

  /** Circuit signature declared inside an external {@code contract} block. */
  public static final IElementType EXTERNAL_CIRCUIT = new CompactElementType("EXTERNAL_CIRCUIT");

  /** Contract implementation marker: {@code contract implements Token;}. */
  public static final IElementType IMPLEMENTS_DECLARATION = new CompactElementType("IMPLEMENTS_DECLARATION");

  /** Type alias: {@code type Amount = Uint<64>;} or {@code new type TokenId = Bytes<32>;}. */
  public static final IElementType TYPE_ALIAS_DECLARATION = new CompactElementType("TYPE_ALIAS_DECLARATION");

  /** On-chain ledger state field: {@code ledger counter: Counter;} or {@code sealed ledger owner: Bytes<32>;}. */
  public static final IElementType LEDGER_DECLARATION = new CompactElementType("LEDGER_DECLARATION");

  /** Off-chain witness function signature: {@code witness secretKey(): Bytes<32>;}. */
  public static final IElementType WITNESS_DECLARATION = new CompactElementType("WITNESS_DECLARATION");

  /** Contract initializer: {@code constructor(init: Field) { ... }}. */
  public static final IElementType CONSTRUCTOR_DEFINITION = new CompactElementType("CONSTRUCTOR_DEFINITION");

  /** Zero-knowledge circuit definition: {@code export circuit add(a: Field, b: Field): Field { return a + b; }}. */
  public static final IElementType CIRCUIT_DEFINITION = new CompactElementType("CIRCUIT_DEFINITION");

  // =========================================================
  // Parameters, Generics & Patterns
  // =========================================================

  /** Generic parameter declaration list on modules/structs/circuits: {@code <T, #N>}. */
  public static final IElementType GENERIC_PARAMETER_LIST = new CompactElementType("GENERIC_PARAMETER_LIST");

  /** Single generic type or size parameter: {@code T} or {@code #N}. */
  public static final IElementType GENERIC_PARAMETER = new CompactElementType("GENERIC_PARAMETER");

  /** Generic argument list at call/type/struct sites: {@code <Field, 32>}. */
  public static final IElementType GENERIC_ARGUMENT_LIST = new CompactElementType("GENERIC_ARGUMENT_LIST");

  /** Single type or size argument inside {@code <...>}: {@code Field} or {@code 32}. */
  public static final IElementType GENERIC_ARGUMENT = new CompactElementType("GENERIC_ARGUMENT");

  /** Typed identifier parameter list: {@code (a: Field, b: Field)}. */
  public static final IElementType SIMPLE_PARAMETER_LIST = new CompactElementType("SIMPLE_PARAMETER_LIST");

  /** Destructuring parameter list: {@code ([a, b]: [Field, Field])}. */
  public static final IElementType PATTERN_PARAMETER_LIST = new CompactElementType("PATTERN_PARAMETER_LIST");

  /** Lambda parameter list (types optional): {@code (x: Field)} or {@code (x, y)}. */
  public static final IElementType ARROW_PARAMETER_LIST = new CompactElementType("ARROW_PARAMETER_LIST");

  /** Identifier with mandatory type annotation: {@code x: Field}. */
  public static final IElementType TYPED_ID = new CompactElementType("TYPED_ID");

  /** Destructuring pattern with mandatory type annotation: {@code [a, b]: [Field, Field]}. */
  public static final IElementType TYPED_PATTERN = new CompactElementType("TYPED_PATTERN");

  /** Pattern with optional type annotation (used in {@code const} &amp; lambdas): {@code x} or {@code x: Field}. */
  public static final IElementType OPTIONALLY_TYPED_PATTERN = new CompactElementType("OPTIONALLY_TYPED_PATTERN");

  /** Binding/destructuring pattern: {@code x}, {@code [a, b]}, or {@code { x, y: z }}. */
  public static final IElementType PATTERN = new CompactElementType("PATTERN");

  /** Single field inside a struct destructuring pattern: {@code x} or {@code y: z}. */
  public static final IElementType PATTERN_STRUCT_ELEMENT = new CompactElementType("PATTERN_STRUCT_ELEMENT");

  /** Explicit return type annotation on circuits/lambdas: {@code : Field}. */
  public static final IElementType RETURN_TYPE = new CompactElementType("RETURN_TYPE");

  // =========================================================
  // Types
  // =========================================================

  /** Named or generic user type reference: {@code Point}, {@code Maybe<Field>}, or {@code #N}. */
  public static final IElementType TYPE_REFERENCE = new CompactElementType("TYPE_REFERENCE");

  /** Built-in Compact type: {@code Field}, {@code Boolean}, {@code Uint<64>}, {@code Bytes<32>}, {@code Vector<4, Field>}. */
  public static final IElementType BUILTIN_TYPE = new CompactElementType("BUILTIN_TYPE");

  /** Tuple type: {@code [Field, Boolean]} or empty unit {@code []}. */
  public static final IElementType TUPLE_TYPE = new CompactElementType("TUPLE_TYPE");

  /** Compile-time size operand in types/slices/ranges: {@code 32} or {@code N} in {@code Bytes<32>}. */
  public static final IElementType TYPE_SIZE = new CompactElementType("TYPE_SIZE");

  // =========================================================
  // Statements & Sequences
  // =========================================================

  /** Braced statement block: {@code { const x = 1; return x; }}. */
  public static final IElementType BLOCK = new CompactElementType("BLOCK");

  /** Conditional statement: {@code if (cond) { ... } else { ... }}. */
  public static final IElementType IF_STATEMENT = new CompactElementType("IF_STATEMENT");

  /** Bounded loop: {@code for (const i of 0..10) { ... }} or {@code for (const x of items) { ... }}. */
  public static final IElementType FOR_STATEMENT = new CompactElementType("FOR_STATEMENT");

  /** Local or exported constant declaration: {@code const a = 1, b = 2;}. */
  public static final IElementType CONST_STATEMENT = new CompactElementType("CONST_STATEMENT");

  /** Single {@code pattern = value} binding inside a {@code const} statement. */
  public static final IElementType CONST_BINDING = new CompactElementType("CONST_BINDING");

  /** Return statement: {@code return a + b;} or {@code return;}. */
  public static final IElementType RETURN_STATEMENT = new CompactElementType("RETURN_STATEMENT");

  /** Standalone expression used as a statement: {@code emit(x);} or {@code x += 1;}. */
  public static final IElementType EXPR_STATEMENT = new CompactElementType("EXPR_STATEMENT");

  /**
   * Comma-separated list of 0+ expressions (call args, parens, index, ternary branch, statement exprs).
   * Example: {@code a, b} in {@code foo(a, b)}, or empty inside {@code foo()}.
   */
  public static final IElementType EXPRESSION_SEQUENCE = new CompactElementType("EXPRESSION_SEQUENCE");

  // =========================================================
  // Expressions
  // =========================================================

  /**
   * Binary operator expression (Pratt precedence 0..6, excluding {@code as}).
   * Examples: {@code a + b}, {@code b * c}, {@code x == y}, {@code a < b}, {@code p && q}, {@code p || q}.
   */
  public static final IElementType BINARY_EXPR = new CompactElementType("BINARY_EXPR");

  /**
   * Explicit type cast expression using {@code as} (RHS parsed as a type, not an expression).
   * Example: {@code x as Field}, {@code n as Uint<64>}.
   */
  public static final IElementType CAST_EXPR = new CompactElementType("CAST_EXPR");

  /**
   * Conditional ternary expression.
   * Example: {@code a == 0 ? 1 : a + 1}.
   */
  public static final IElementType TERNARY_EXPR = new CompactElementType("TERNARY_EXPR");

  /**
   * Right-associative assignment or compound assignment expression.
   * Examples: {@code x = 1}, {@code x += 1}, {@code x -= 1}, {@code a = b = 0}.
   */
  public static final IElementType ASSIGN_EXPR = new CompactElementType("ASSIGN_EXPR");

  /**
   * Right-associative prefix unary expression.
   * Examples: {@code !flag}, {@code -x}, {@code !!ok}.
   */
  public static final IElementType UNARY_EXPR = new CompactElementType("UNARY_EXPR");

  /**
   * Postfix bracket indexing expression.
   * Example: {@code items[0]}, {@code matrix[i][j]}.
   */
  public static final IElementType INDEX_EXPR = new CompactElementType("INDEX_EXPR");

  /**
   * Postfix field/member access (without trailing {@code (...)} call).
   * Example: {@code token.field}, {@code pair.left}.
   */
  public static final IElementType MEMBER_EXPR = new CompactElementType("MEMBER_EXPR");

  /**
   * Function, generic function, method, or chained invocation expression.
   * Examples: {@code foo(a)}, {@code f<Field>(a)}, {@code obj.method(b)}, {@code getFn()(x)}.
   */
  public static final IElementType CALL_EXPR = new CompactElementType("CALL_EXPR");

  /**
   * Built-in {@code map(...)} higher-order collection expression.
   * Example: {@code map(items, (x: Field) => x + 1)}.
   */
  public static final IElementType MAP_EXPR = new CompactElementType("MAP_EXPR");

  /**
   * Built-in {@code fold(...)} reduction expression.
   * Example: {@code fold(items, 0, (acc: Field, item: Field) => acc + item)}.
   */
  public static final IElementType FOLD_EXPR = new CompactElementType("FOLD_EXPR");

  /**
   * Built-in {@code slice<Length>(...)} sub-array/bytes extraction expression.
   * Example: {@code slice<4>(bytes, 0)}.
   */
  public static final IElementType SLICE_EXPR = new CompactElementType("SLICE_EXPR");

  /**
   * Tuple or vector literal expression (supports {@code ...} spread elements).
   * Examples: {@code [1, 2, 3]}, {@code [a, ...items]}, {@code []}.
   */
  public static final IElementType TUPLE_EXPR = new CompactElementType("TUPLE_EXPR");

  /**
   * Byte-array literal expression (distinguished from {@code Bytes<N>} type by {@code '['}).
   * Example: {@code Bytes[1, 2, 3]}.
   */
  public static final IElementType BYTES_EXPR = new CompactElementType("BYTES_EXPR");

  /**
   * Struct instantiation literal (with optional generic arguments).
   * Examples: {@code Point { x: 1, y: 2 }}, {@code S<Field> { value: b }}, {@code Point { ...base, x }}.
   */
  public static final IElementType STRUCT_LITERAL_EXPR = new CompactElementType("STRUCT_LITERAL_EXPR");

  /**
   * Built-in circuit assertion expression.
   * Example: {@code assert(a > 0, "must be positive")}.
   */
  public static final IElementType ASSERT_EXPR = new CompactElementType("ASSERT_EXPR");

  /**
   * Built-in event/value emission expression.
   * Example: {@code emit(x)}.
   */
  public static final IElementType EMIT_EXPR = new CompactElementType("EMIT_EXPR");

  /**
   * Built-in witness disclosure expression marking private data as intentionally public.
   * Example: {@code disclose(secret as Field)}.
   */
  public static final IElementType DISCLOSE_EXPR = new CompactElementType("DISCLOSE_EXPR");

  /**
   * Identifier reference to a variable, parameter, constant, or circuit/ledger symbol.
   * Example: {@code a}, {@code counter}.
   */
  public static final IElementType REFERENCE_EXPR = new CompactElementType("REFERENCE_EXPR");

  /**
   * Constant literal expression (boolean, natural number, or string).
   * Examples: {@code true}, {@code false}, {@code 42}, {@code 0xff}, {@code "hello"}.
   * Also used as a safe fallback AST container when an expression fails to parse.
   */
  public static final IElementType LITERAL_EXPR = new CompactElementType("LITERAL_EXPR");

  /**
   * Built-in {@code pad(...)} byte/string padding expression.
   * Example: {@code pad(32, "a")}.
   */
  public static final IElementType PAD_EXPR = new CompactElementType("PAD_EXPR");

  /**
   * Built-in zero/default value expression for a type.
   * Example: {@code default<Field>}, {@code default<Bytes<32>>}.
   */
  public static final IElementType DEFAULT_EXPR = new CompactElementType("DEFAULT_EXPR");

  /**
   * Parenthesized grouping expression.
   * Example: {@code (a + b)}.
   */
  public static final IElementType PAREN_EXPR = new CompactElementType("PAREN_EXPR");

  /**
   * Anonymous arrow function expression with expression or block body.
   * Examples: {@code (x: Field) => x + 1}, {@code (x): Field => { return x; }}.
   */
  public static final IElementType LAMBDA_EXPR = new CompactElementType("LAMBDA_EXPR");

  /**
   * Single element inside a {@link #TUPLE_EXPR} (plain expression or {@code ...} spread).
   * Examples: {@code a} and {@code ...items} in {@code [a, ...items]}.
   */
  public static final IElementType TUPLE_ARG = new CompactElementType("TUPLE_ARG");

  /**
   * Single field entry inside a {@link #STRUCT_LITERAL_EXPR} (keyed, shorthand, or {@code ...} spread).
   * Examples: {@code x: 1}, {@code x}, and {@code ...base} in {@code Point { ...base, x: 1, y }}.
   */
  public static final IElementType STRUCT_ARG = new CompactElementType("STRUCT_ARG");

  private CompactElementTypes() {
  }
}
