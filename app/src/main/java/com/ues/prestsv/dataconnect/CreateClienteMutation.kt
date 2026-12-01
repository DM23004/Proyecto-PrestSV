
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



public interface CreateClienteMutation :
    com.google.firebase.dataconnect.generated.GeneratedMutation<
      PrestsvConnector,
      CreateClienteMutation.Data,
      CreateClienteMutation.Variables
    >
{
  
    @kotlinx.serialization.Serializable
  public data class Variables(
  
    val adminId: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
    val nombreCompleto: String,
  
    val dui: String,
  
    val telefono: String,
  
    val direccion: com.google.firebase.dataconnect.OptionalVariable<String?>,
  
    val estadoGeneral: String,
  
  ) {
    
    
      
      @kotlin.DslMarker public annotation class BuilderDsl

      
      @BuilderDsl
      public interface Builder {
        public var adminId: java.util.UUID
        public var nombreCompleto: String
        public var dui: String
        public var telefono: String
        public var direccion: String?
        public var estadoGeneral: String
        
      }

      public companion object {
        
        @Suppress("NAME_SHADOWING")
        public fun build(
          adminId: java.util.UUID,nombreCompleto: String,dui: String,telefono: String,estadoGeneral: String,
          block_: Builder.() -> Unit
        ): Variables {
          var adminId= adminId
            var nombreCompleto= nombreCompleto
            var dui= dui
            var telefono= telefono
            var direccion: com.google.firebase.dataconnect.OptionalVariable<String?> =
                com.google.firebase.dataconnect.OptionalVariable.Undefined
            var estadoGeneral= estadoGeneral
            

          return object : Builder {
            override var adminId: java.util.UUID
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { adminId = value_ }
              
            override var nombreCompleto: String
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { nombreCompleto = value_ }
              
            override var dui: String
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { dui = value_ }
              
            override var telefono: String
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { telefono = value_ }
              
            override var direccion: String?
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { direccion = com.google.firebase.dataconnect.OptionalVariable.Value(value_) }
              
            override var estadoGeneral: String
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { estadoGeneral = value_ }
              
            
          }.apply(block_)
          .let {
            Variables(
              adminId=adminId,nombreCompleto=nombreCompleto,dui=dui,telefono=telefono,direccion=direccion,estadoGeneral=estadoGeneral,
            )
          }
        }
      }
    
  }
  

  
    @kotlinx.serialization.Serializable
  public data class Data(
  
    val cliente_insert: ClienteKey,
  
  ) {
    
    
  }
  

  public companion object {
    public val operationName: String = "CreateCliente"

    public val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data> =
      kotlinx.serialization.serializer()

    public val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables> =
      kotlinx.serialization.serializer()
  }
}

public fun CreateClienteMutation.ref(
  
    adminId: java.util.UUID,nombreCompleto: String,dui: String,telefono: String,estadoGeneral: String,

  
    block_: CreateClienteMutation.Variables.Builder.() -> Unit = {}
  
): com.google.firebase.dataconnect.MutationRef<
    CreateClienteMutation.Data,
    CreateClienteMutation.Variables
  > =
  ref(
    
      CreateClienteMutation.Variables.build(
        adminId=adminId,nombreCompleto=nombreCompleto,dui=dui,telefono=telefono,estadoGeneral=estadoGeneral,
  
    block_
      )
    
  )

public suspend fun CreateClienteMutation.execute(

  
    
      adminId: java.util.UUID,nombreCompleto: String,dui: String,telefono: String,estadoGeneral: String,

  
    block_: CreateClienteMutation.Variables.Builder.() -> Unit = {}

  ): com.google.firebase.dataconnect.MutationResult<
    CreateClienteMutation.Data,
    CreateClienteMutation.Variables
  > =
  ref(
    
      adminId=adminId,nombreCompleto=nombreCompleto,dui=dui,telefono=telefono,estadoGeneral=estadoGeneral,
  
    block_
    
  ).execute()


