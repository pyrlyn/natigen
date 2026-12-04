package io.github.pyrlyn.natigen.backend.jvm

import io.github.pyrlyn.natigen.model.ApiModel
import io.github.pyrlyn.natigen.model.EnumConstant
import io.github.pyrlyn.natigen.model.EnumDecl
import io.github.pyrlyn.natigen.model.Field
import io.github.pyrlyn.natigen.model.FunctionDecl
import io.github.pyrlyn.natigen.model.Header
import io.github.pyrlyn.natigen.model.HeaderRole
import io.github.pyrlyn.natigen.model.IntegerKind
import io.github.pyrlyn.natigen.model.Language
import io.github.pyrlyn.natigen.model.Parameter
import io.github.pyrlyn.natigen.model.Record
import io.github.pyrlyn.natigen.model.RecordKind
import io.github.pyrlyn.natigen.model.SourceLocation
import io.github.pyrlyn.natigen.model.TypeRef
import io.github.pyrlyn.natigen.model.Typedef

internal val HERE = SourceLocation("/lib/a.h", 1, 1)

internal fun model(
    target: String = "arm64-apple-macosx",
    build: (ApiModel) -> ApiModel = { it },
): ApiModel = build(
    ApiModel(
        target = target,
        language = Language.C,
        headers = listOf(Header("/lib/a.h", "a.h", HeaderRole.INPUT)),
        compilerOptions = emptyList(),
        functions = emptyList(),
        records = emptyList(),
        enums = emptyList(),
        typedefs = emptyList(),
        macros = emptyList(),
        cppDeclarations = emptyList(),
    ),
)

internal val int = TypeRef.Integer(IntegerKind.INT)
internal val char = TypeRef.Integer(IntegerKind.CHAR)
internal val short = TypeRef.Integer(IntegerKind.SHORT)
internal val double = TypeRef.Floating(io.github.pyrlyn.natigen.model.FloatingKind.DOUBLE)
internal val float = TypeRef.Floating(io.github.pyrlyn.natigen.model.FloatingKind.FLOAT)

internal fun ptr(pointee: TypeRef, const: Boolean = false) = TypeRef.Pointer(pointee, const)

internal fun function(name: String, result: TypeRef, vararg parameters: Pair<String, TypeRef>, variadic: Boolean = false) =
    FunctionDecl(name, result, parameters.map { Parameter(it.first, it.second) }, variadic, HERE)

internal fun struct(name: String, size: Long?, alignment: Long?, vararg fields: Field, packed: Boolean = false, kind: RecordKind = RecordKind.STRUCT) =
    Record(name, kind, fields.toList(), complete = size != null, packed = packed, size = size, alignment = alignment, location = HERE)

internal fun field(name: String, type: TypeRef, bits: Int? = null) = Field(name, type, bits)

internal fun typedef(name: String, target: TypeRef) = Typedef(name, target, HERE)

internal fun enum(name: String, type: TypeRef, vararg constants: Pair<String, Long>) =
    EnumDecl(name, type, false, constants.map { EnumConstant(it.first, it.second) }, HERE)
