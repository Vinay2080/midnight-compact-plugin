package dev.verloren.midnight.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.util.PsiTreeUtil;
import dev.verloren.midnight.lexer.CompactTokenTypes;
import dev.verloren.midnight.parser.CompactElementTypes;
import dev.verloren.midnight.type.CompactPrimitiveType;
import dev.verloren.midnight.type.CompactType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * PSI implementation of an external circuit declaration wrapping an AST composite node.
 *
 * <h3>IntelliJ Platform Lifecycle &amp; Subsystem Role</h3>
 * <p>Instantiated by {@link CompactElementFactory#createElement(ASTNode)} when parsing
 * {@link dev.verloren.midnight.parser.CompactElementTypes#EXTERNAL_CIRCUIT}.
 * Fulfills {@link CompactExternalCircuit}:
 * <ul>
 *   <li><b>Return Type Extraction:</b> Resolves the trailing return type via {@link #getReturnTypeElement()}
 *       and {@link #getType()}, mapping empty tuple {@code []} returns to {@code Void}.</li>
 *   <li><b>Purity Flag:</b> Inspects child AST tokens for {@link CompactTokenTypes#PURE} via {@link #isPure()}.</li>
 *   <li><b>Presentation:</b> Inherits from {@link CompactNamedElementImpl}, rendering a Method icon in Structure View.</li>
 *   <li><b>Visitor Dispatch:</b> Dispatches {@link CompactVisitor#visitExternalCircuit(CompactExternalCircuit)}.</li>
 * </ul>
 * </p>
 *
 * <h3>Threading Contract</h3>
 * <ul>
 *   <li><b>Read Action:</b> Calling {@link #isPure()}, {@link #getReturnTypeElement()}, {@link #getType()}, or {@link #getName()}
 *       requires an active platform Read Action ({@code @RequiresReadLock}).</li>
 *   <li><b>Write Action:</b> Renaming via {@link #setName(String)} requires a Write Action on the EDT.</li>
 * </ul>
 *
 * @see CompactExternalCircuit
 * @see CompactExternalContractDeclaration
 * @see CompactNamedElementImpl
 */
public class CompactExternalCircuitImpl extends CompactNamedElementImpl implements CompactExternalCircuit {

  /**
   * Constructs an external circuit PSI node wrapping the AST composite node.
   *
   * @param node the AST node representing the external circuit signature
   */
  public CompactExternalCircuitImpl(@NotNull ASTNode node) {
    super(node);
  }

  /**
   * Returns the declared return type PSI element child if present.
   *
   * @return trailing {@link CompactTypeElement}, or {@code null} when returning {@code []} or incomplete
   */
  @Override
  public @Nullable CompactTypeElement getReturnTypeElement() {
    CompactTypeElement[] typeElements = PsiTreeUtil.getChildrenOfType(this, CompactTypeElement.class);
    if (typeElements != null && typeElements.length > 0) {
      return typeElements[typeElements.length - 1];
    }
    return null;
  }

  /**
   * Evaluates the semantic return type of this external circuit signature.
   *
   * @return the declared {@link CompactType}, {@code Void} for empty tuple {@code []}, or {@link CompactPrimitiveType#UNKNOWN}
   */
  @Override
  public @NotNull CompactType getType() {
    CompactTypeElement returnType = getReturnTypeElement();
    if (returnType != null) {
      return returnType.getType();
    }
    ASTNode tupleType = getNode().findChildByType(CompactElementTypes.TUPLE_TYPE);
    if (tupleType != null && PsiTreeUtil.findChildOfType(tupleType.getPsi(), CompactTypeElement.class) == null) {
      return new CompactPrimitiveType("Void");
    }
    return CompactPrimitiveType.UNKNOWN;
  }

  /**
   * Checks whether this circuit signature has the {@code pure} keyword token.
   *
   * @return {@code true} if marked pure; {@code false} otherwise
   */
  @Override
  public boolean isPure() {
    return getNode().findChildByType(CompactTokenTypes.PURE) != null;
  }

  /**
   * Dispatches this element to {@link CompactVisitor#visitExternalCircuit(CompactExternalCircuit)}.
   *
   * @param visitor the Compact-specific visitor inspecting this element
   */
  @Override
  public void accept(@NotNull CompactVisitor visitor) {
    visitor.visitExternalCircuit(this);
  }
}
