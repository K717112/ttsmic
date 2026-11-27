@echo off
rem Rebuild TtsMic without Gradle/Loom. Compile-time only: the Minecraft jar, Simple Voice Chat,
rem fabric-loader, sponge-mixin, slf4j and brigadier are read from the local PCL2 install.
rem None of them are packaged into the output jar.
setlocal
set MC=D:/pcl2/.minecraft
set GAME=%MC%/versions/神秘英语服/26.1.2-Fabric 0.19.5.jar
set SVC=%MC%/versions/神秘英语服/mods/[简单的语音聊天] voicechat-fabric-2.6.24+26.1.2.jar
set LOADER=%MC%/libraries/net/fabricmc/fabric-loader/0.19.5/fabric-loader-0.19.5.jar
set MIXIN=%MC%/libraries/net/fabricmc/sponge-mixin/0.17.4+mixin.0.8.7/sponge-mixin-0.17.4+mixin-0.8.7.jar
set SLF4J=%MC%/libraries/org/slf4j/slf4j-api/2.0.16/slf4j-api-2.0.16.jar
set BRIG=%MC%/libraries/com/mojang/brigadier/1.2.9/brigadier-1.2.9.jar
set CP=%GAME%;%SVC%;%LOADER%;%MIXIN%;%SLF4J%;%BRIG%

if exist build rmdir /s /q build
mkdir build\classes
dir /s /b src\main\java\*.java > build\sources.txt
javac --release 25 -encoding UTF-8 -cp "%CP%" -d build\classes @build\sources.txt || exit /b 1
jar --create --file ttsmic-1.1.0.jar -C build\classes . -C src\main\resources .
echo built ttsmic-1.1.0.jar
endlocal
