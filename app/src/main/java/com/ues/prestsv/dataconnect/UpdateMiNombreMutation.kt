
@file:Suppress(
    "KotlinRedundantDiagnosticSuppress",
    "PropertyName",
    "MayBeConstant",
    "RedundantVisibilityModifier",
    "RedundantCompanionReference",
    "RemoveEmptyClassBody",
    "SpellCheckingInspection",
    "unused",
)

package com.ues.prestsv.dataconnect



public interface UpdateMiNombreMutation :
    com.google.firebase.dataconnect.generated.GeneratedMutation<
            PrestsvConnector,
            UpdateMiNombreMutation.Data,
            UpdateMiNombreMutation.Variables
            >
{

    @kotlinx.serialization.Serializable
    public data class Variables(

        val nombre: String,

        ) {


    }



    @kotlinx.serialization.Serializable
    public data class Data(

        val user_update: UserKey?,

        ) {


    }


    public companion object {
        public val operationName: String = "UpdateMiNombre"

        public val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data> =
            kotlinx.serialization.serializer()

        public val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables> =
            kotlinx.serialization.serializer()
    }
}

public fun UpdateMiNombreMutation.ref(

    nombre: String,



    ): com.google.firebase.dataconnect.MutationRef<
        UpdateMiNombreMutation.Data,
        UpdateMiNombreMutation.Variables
        > =
    ref(

        UpdateMiNombreMutation.Variables(
            nombre=nombre,

            )

    )

public suspend fun UpdateMiNombreMutation.execute(



    nombre: String,



    ): com.google.firebase.dataconnect.MutationResult<
        UpdateMiNombreMutation.Data,
        UpdateMiNombreMutation.Variables
        > =
    ref(

        nombre=nombre,


        ).execute()


