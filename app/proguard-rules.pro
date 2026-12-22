# Keep useful source information in release crash reports while allowing R8 to
# optimize the rest of the application. Room and TensorFlow Lite publish their
# own consumer rules.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
