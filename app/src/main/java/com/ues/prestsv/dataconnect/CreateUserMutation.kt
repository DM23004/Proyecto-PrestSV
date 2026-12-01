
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



public interface CreateUserMutation :
    com.google.firebase.dataconnect.generated.GeneratedMutation<
      PrestsvConnector,
      CreateUserMutation.Data,
      CreateUserMutation.Variables
    >
{
  
    @kotlinx.serialization.Serializable
  public data class Variables(
  
    val uid: String,
  
    val nombre: String,
  
    val email: String,
  
    val rol: String,
  
    val preferenciaTema: com.google.firebase.dataconnect.OptionalVariable<Boolean?>,
  
    val notificacionesActivas: com.google.firebase.dataconnect.OptionalVariable<Boolean?>,
  
  ) {
    
    
      
      @kotlin.DslMarker public annotation class BuilderDsl

      
      @BuilderDsl
      public interface Builder {
        public var uid: String
        public var nombre: String
        public var email: String
        public var rol: String
        public var preferenciaTema: Boolean?
        public var notificacionesActivas: Boolean?
        
      }

      public companion object {
        
        @Suppress("NAME_SHADOWING")
        public fun build(
          uid: String,nombre: String,email: String,rol: String,
          block_: Builder.() -> Unit
        ): Variables {
          var uid= uid
            var nombre= nombre
            var email= email
            var rol= rol
            var preferenciaTema: com.google.firebase.dataconnect.OptionalVariable<Boolean?> =
                com.google.firebase.dataconnect.OptionalVariable.Undefined
            var notificacionesActivas: com.google.firebase.dataconnect.OptionalVariable<Boolean?> =
                com.google.firebase.dataconnect.OptionalVariable.Undefined
            

          return object : Builder {
            override var uid: String
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { uid = value_ }
              
            override var nombre: String
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { nombre = value_ }
              
            override var email: String
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { email = value_ }
              
            override var rol: String
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { rol = value_ }
              
            override var preferenciaTema: Boolean?
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { preferenciaTema = com.google.firebase.dataconnect.OptionalVariable.Value(value_) }
              
            override var notificacionesActivas: Boolean?
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { notificacionesActivas = com.google.firebase.dataconnect.OptionalVariable.Value(value_) }
              
            
          }.apply(block_)
          .let {
            Variables(
              uid=uid,nombre=nombre,email=email,rol=rol,preferenciaTema=preferenciaTema,notificacionesActivas=notificacionesActivas,
            )
          }
        }
      }
    
  }
  

  
    @kotlinx.serialization.Serializable
  public data class Data(
  
    val user_insert: UserKey,
  
  ) {
    
    
  }
  

  public companion object {
    public val operationName: String = "CreateUser"

    public val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data> =
      kotlinx.serialization.serializer()

    public val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables> =
      kotlinx.serialization.serializer()
  }
}

public fun CreateUserMutation.ref(
  
    uid: String,nombre: String,email: String,rol: String,

  
    block_: CreateUserMutation.Variables.Builder.() -> Unit = {}
  
): com.google.firebase.dataconnect.MutationRef<
    CreateUserMutation.Data,
    CreateUserMutation.Variables
  > =
  ref(
    
      CreateUserMutation.Variables.build(
        uid=uid,nombre=nombre,email=email,rol=rol,
  
    block_
      )
    
  )

public suspend fun CreateUserMutation.execute(


  uid: String, nombre: String, email: String, rol: String,


  block_: CreateUserMutation.Variables.Builder.() -> Unit = {},
  notificacionesActivas: Boolean,
  preferenciaTema: Boolean

): com.google.firebase.dataconnect.MutationResult<
    CreateUserMutation.Data,
    CreateUserMutation.Variables
  > =
  ref(
    
      uid=uid,nombre=nombre,email=email,rol=rol,
  
    block_
    
  ).execute()


