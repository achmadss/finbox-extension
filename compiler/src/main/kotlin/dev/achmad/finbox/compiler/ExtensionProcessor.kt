package dev.achmad.finbox.compiler

import com.google.devtools.ksp.getAllSuperTypes
import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.Modifier

private const val SOURCE_ANNOTATION = "dev.achmad.finbox.extension.annotation.Source"

/**
 * Every source interface, by qualified name and by the name the generated file
 * imports it under.
 *
 * A list rather than a check for the `Source` marker alone, because the
 * generated class delegates to the instance and Kotlin needs each interface
 * named to delegate it. A second source kind is one more entry.
 */
private val SOURCES = mapOf("dev.achmad.finbox.extension.EmailSource" to "EmailSource")

/** Must match GENERATED_CLASS in FinboxExtensionPlugin, which puts it in the manifest. */
private const val GENERATED_PACKAGE = "dev.achmad.finbox.extension.generated"
private const val GENERATED_CLASS = "GeneratedExtension"

/**
 * Re-exports the single `@Source` class under a fixed name, turning a typo'd
 * class name from a runtime failure on the phone into a build error.
 */
class ExtensionProcessor(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger,
) : SymbolProcessor {

    private var invoked = false

    override fun process(resolver: Resolver): List<KSAnnotated> {
        if (invoked) return emptyList()
        invoked = true

        val annotated = resolver.getSymbolsWithAnnotation(SOURCE_ANNOTATION)
            .filterIsInstance<KSClassDeclaration>()
            .toList()

        val decl = when {
            annotated.isEmpty() -> {
                logger.error(
                    "No @Source class found. Annotate this extension's entry point with " +
                        "@dev.achmad.finbox.extension.annotation.Source.",
                )
                return emptyList()
            }
            annotated.size > 1 -> {
                val names = annotated.joinToString { it.qualifiedName?.asString().orEmpty() }
                logger.error(
                    "Exactly one @Source class is allowed per extension, found ${annotated.size}: $names.",
                    annotated.first(),
                )
                return emptyList()
            }
            else -> annotated.single()
        }

        // Which capabilities it actually has, rather than what it says it has.
        // A class implementing no source would load on the phone and then be
        // asked for nothing, so this is a build error instead.
        val implemented = decl.getAllSuperTypes()
            .mapNotNull { SOURCES[it.declaration.qualifiedName?.asString()] }
            .distinct()
            .toList()
        if (implemented.isEmpty()) {
            logger.error(
                "@Source class must implement at least one source interface: " +
                    SOURCES.values.joinToString(),
                decl,
            )
            return emptyList()
        }
        if (decl.classKind != ClassKind.CLASS && decl.classKind != ClassKind.OBJECT) {
            logger.error("@Source must be on a class or object, not a ${decl.classKind}.", decl)
            return emptyList()
        }
        if (Modifier.ABSTRACT in decl.modifiers) {
            logger.error("@Source class must be concrete; the app instantiates it reflectively.", decl)
            return emptyList()
        }
        if (decl.primaryConstructor?.parameters?.isNotEmpty() == true) {
            logger.error("@Source class must have a no-argument constructor.", decl)
            return emptyList()
        }

        val fqn = decl.qualifiedName?.asString() ?: run {
            logger.error("@Source class must be top-level and named.", decl)
            return emptyList()
        }

        val instance = if (decl.classKind == ClassKind.OBJECT) fqn else "$fqn()"

        codeGenerator.createNewFile(
            dependencies = Dependencies(aggregating = false, decl.containingFile!!),
            packageName = GENERATED_PACKAGE,
            fileName = GENERATED_CLASS,
        ).bufferedWriter().use { out ->
            val imports = implemented.joinToString("\n") { "|import dev.achmad.finbox.extension.$it" }
            val delegates = implemented.joinToString(", ") { "$it by $instance" }
            out.write(
                """
                |// Generated from @Source on $fqn. Do not edit.
                |package $GENERATED_PACKAGE
                |
                $imports
                |
                |class $GENERATED_CLASS : $delegates
                |
                """.trimMargin(),
            )
        }

        return emptyList()
    }
}

class ExtensionProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor =
        ExtensionProcessor(environment.codeGenerator, environment.logger)
}
