package dev.verloren.midnight.psi;

import com.intellij.lang.ASTNode;
import com.intellij.openapi.util.RecursionGuard;
import com.intellij.openapi.util.RecursionManager;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.psi.util.PsiTreeUtil;
import dev.verloren.midnight.lexer.CompactTokenTypes;
import dev.verloren.midnight.parser.CompactElementTypes;
import dev.verloren.midnight.reference.CompactTypeReference;
import dev.verloren.midnight.resolve.CompactResolveUtil;
import dev.verloren.midnight.type.CompactLedgerAdtRegistry;
import dev.verloren.midnight.type.CompactParameterizedType;
import dev.verloren.midnight.type.CompactPrimitiveType;
import dev.verloren.midnight.type.CompactType;
import dev.verloren.midnight.type.CompactTypeInferenceUtil;
import dev.verloren.midnight.type.CompactTypeSubstitutor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * PSI implementation of a type reference element wrapping an AST composite node.
 *
 * <h3>IntelliJ Platform Lifecycle &amp; Subsystem Role</h3>
 * <p>Instantiated by {@link CompactElementFactory#createElement(ASTNode)} when parsing
 * {@link dev.verloren.midnight.parser.CompactElementTypes#TYPE_REFERENCE}.
 * Represents references to user-defined types (structs, enums, type aliases), Ledger ADTs,
 * or generic type parameters occurring in type signatures, parameter annotations, and return types.</p>
 *
 * <h3>Type Resolution Pipeline</h3>
 * <p>When evaluating {@link #getType()}:
 * <ol>
 *   <li>Parameterized types with angle brackets (e.g. {@code Map<Bytes<32>, Boolean>} or
 *       {@code Box<Field>}) are parsed into structured {@link CompactParameterizedType} instances
 *       with whitespace/newline normalization; if the base identifier resolves to a parameterized
 *       {@link CompactTypeDefinition} alias, type arguments are substituted into its target type.</li>
 *   <li>Non-parameterized references resolve via {@link #getReference()} (unwrapping imports) and
 *       delegate to the target {@link CompactTypeElement}.</li>
 *   <li>Falls back to built-in primitive/ADT names if unresolved.</li>
 * </ol>
 * All resolution is guarded by {@link #TYPE_REF_GUARD} to prevent infinite recursion on cyclic aliases.</p>
 *
 * <h3>Threading Contract</h3>
 * <ul>
 *   <li><b>Read Action:</b> Calling {@link #getType()}, {@link #getReference()}, {@link #findIdentifierChild()},
 *       and {@link #getReferences()} requires an active platform Read Action ({@code @RequiresReadLock}).</li>
 *   <li><b>Write Action:</b> Read-only element; modifications occur via editor commands.</li>
 * </ul>
 *
 * @see CompactTypeElement
 * @see CompactTypeReference
 * @see CompactResolveUtil
 */
public class CompactTypeReferenceImpl extends CompactPsiElement implements CompactTypeElement {
  /**
   * Thread-safe recursion guard preventing stack overflows on cyclic type aliases.
   */
  private static final RecursionGuard<PsiElement> TYPE_REF_GUARD =
      RecursionManager.createGuard("CompactTypeReferenceType");

  /**
   * Constructs a type reference PSI node wrapping the AST composite node.
   *
   * @param node the AST node representing the type reference
   */
  public CompactTypeReferenceImpl(@NotNull ASTNode node) {
    super(node);
  }

  /**
   * Resolves the static {@link CompactType} denoted by this type reference.
   *
   * @return the resolved {@link CompactType}, or {@link CompactPrimitiveType#UNKNOWN}
   */
  @Override
  public @NotNull CompactType getType() {
    CompactType computed = TYPE_REF_GUARD.doPreventingRecursion(this, false, this::resolveTypeUncached);
    return computed != null ? computed : CompactPrimitiveType.UNKNOWN;
  }

  private @NotNull CompactType resolveTypeUncached() {
    String text = getText();
    if (text.contains("<")) {
      return resolveParameterizedType(text);
    }
    PsiElement resolved = resolveTargetDeclaration();
    if (resolved instanceof CompactTypeElement typeElement) {
      return typeElement.getType();
    }
    // Handle builtin types by text if resolution fails
    if ("Boolean".equals(text)) return CompactPrimitiveType.BOOLEAN;
    if ("Field".equals(text)) return CompactPrimitiveType.FIELD;
    if (CompactPrimitiveType.isNativeCurveType(text) || CompactLedgerAdtRegistry.isRegisteredAdt(text)) {
      return new CompactPrimitiveType(text);
    }
    if (text.startsWith("Uint") || text.startsWith("Bytes") || text.startsWith("Vector")
        || text.startsWith("Either") || text.startsWith("Maybe")) {
      return CompactTypeInferenceUtil.parseType(text);
    }
    return CompactPrimitiveType.UNKNOWN;
  }

  private @NotNull CompactType resolveParameterizedType(@NotNull String text) {
    CompactParameterizedType paramType = buildPsiParameterizedType(text);
    if (paramType != null) {
      PsiElement resolved = resolveTargetDeclaration();
      if (resolved instanceof CompactTypeDefinition typeDef) {
        CompactType targetType = typeDef.getType();
        if (!CompactPrimitiveType.UNKNOWN.equals(targetType)) {
          CompactTypeSubstitutor substitutor =
              CompactTypeInferenceUtil.buildSubstitutor(typeDef, paramType.typeArguments());
          return substitutor.substitute(targetType);
        }
      }
      return paramType;
    }
    return CompactTypeInferenceUtil.parseType(text);
  }

  private @Nullable CompactParameterizedType buildPsiParameterizedType(@NotNull String fallbackText) {
    ASTNode genList = getNode().findChildByType(CompactElementTypes.GENERIC_ARGUMENT_LIST);
    if (genList == null) {
      return CompactTypeInferenceUtil.parseType(fallbackText) instanceof CompactParameterizedType p ? p : null;
    }
    String rawName = resolveRawBaseName(fallbackText);
    List<CompactType> args = new ArrayList<>();
    for (ASTNode child = genList.getFirstChildNode(); child != null; child = child.getTreeNext()) {
      if (child.getElementType() == CompactElementTypes.GENERIC_ARGUMENT) {
        args.add(resolveGenericArgument(child));
      }
    }
    return new CompactParameterizedType(rawName, List.copyOf(args));
  }

  private @NotNull String resolveRawBaseName(@NotNull String fallbackText) {
    PsiElement id = findIdentifierChild();
    if (id != null) {
      return id.getText();
    }
    ASTNode mapNode = getNode().findChildByType(CompactTokenTypes.MAP);
    if (mapNode != null) {
      return mapNode.getText();
    }
    return CompactTypeInferenceUtil.getRawTypeName(fallbackText);
  }

  private static @NotNull CompactType resolveGenericArgument(@NotNull ASTNode argNode) {
    CompactTypeElement typeElem = PsiTreeUtil.getChildOfType(argNode.getPsi(), CompactTypeElement.class);
    if (typeElem != null) {
      CompactType resolved = typeElem.getType();
      if (!CompactPrimitiveType.UNKNOWN.equals(resolved)) {
        return resolved;
      }
      return CompactTypeInferenceUtil.parseType(typeElem.getText());
    }
    ASTNode sizeNode = argNode.findChildByType(CompactElementTypes.TYPE_SIZE);
    if (sizeNode != null) {
      return CompactTypeInferenceUtil.parseType(sizeNode.getText());
    }
    return CompactTypeInferenceUtil.parseType(argNode.getText());
  }

  public @Nullable PsiElement resolveTargetDeclaration() {
    PsiReference ref = getReference();
    if (ref == null) {
      return null;
    }
    PsiElement resolved = ref.resolve();
    if (resolved instanceof CompactImportElementImpl importElement) {
      CompactNamedElement unwrapped = CompactResolveUtil.resolveImportElementSource(importElement);
      if (unwrapped != null) {
        return unwrapped;
      }
    }
    return resolved;
  }

  /**
   * Creates a reference to the type declaration matching this reference element's identifier.
   *
   * @return a {@link CompactTypeReference} pointing to the target type, or {@code null} if no identifier is present
   */
  @Override
  public @Nullable PsiReference getReference() {
    PsiElement identifier = findIdentifierChild();
    if (identifier == null) {
      return null;
    }
    int start = identifier.getTextRange().getStartOffset() - getTextRange().getStartOffset();
    return new CompactTypeReference(this, TextRange.from(start, identifier.getTextLength()));
  }

  /**
   * Locates the underlying AST identifier leaf node representing the type name.
   *
   * @return the identifier {@link PsiElement}, or {@code null} if missing
   */
  public @Nullable PsiElement findIdentifierChild() {
    ASTNode identifier = getNode().findChildByType(CompactTokenTypes.IDENTIFIER);
    return identifier == null ? null : identifier.getPsi();
  }

  /**
   * Returns all PSI references attached to this type reference element.
   *
   * @return an array containing the type reference, or {@link PsiReference#EMPTY_ARRAY}
   */
  @Override
  public PsiReference @NotNull [] getReferences() {
    PsiReference ref = getReference();
    return ref != null ? new PsiReference[]{ref} : PsiReference.EMPTY_ARRAY;
  }
}