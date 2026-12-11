import React, { useMemo, useRef } from 'react';
import { Canvas, useFrame } from '@react-three/fiber';
import { Environment, Float, Lightformer } from '@react-three/drei';
import * as THREE from 'three';

/**
 * Hero 3D scene for the landing page: a two-tone capsule, a small amber capsule and three
 * tablets, floating and slowly turning. The whole group leans towards the mouse and turns a
 * little further as the page scrolls. Lighting is generated locally (Lightformers), so the
 * scene needs no network requests.
 */

const prefersReducedMotion = () =>
  typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;

interface CapsuleProps {
  radius: number;
  length: number;
  topColor: string;
  bottomColor: string;
  position: [number, number, number];
  rotation: [number, number, number];
  spin: number;
}

const Capsule: React.FC<CapsuleProps> = ({ radius, length, topColor, bottomColor, position, rotation, spin }) => {
  const ref = useRef<THREE.Group>(null);
  const half = length / 2;

  const top = useMemo(
    () => new THREE.MeshPhysicalMaterial({ color: topColor, roughness: 0.22, clearcoat: 1, clearcoatRoughness: 0.15 }),
    [topColor],
  );
  const bottom = useMemo(
    () => new THREE.MeshPhysicalMaterial({ color: bottomColor, roughness: 0.3, clearcoat: 1, clearcoatRoughness: 0.2 }),
    [bottomColor],
  );

  useFrame((_, delta) => {
    if (ref.current) ref.current.rotation.y += delta * spin;
  });

  return (
    <group position={position} rotation={rotation}>
      <group ref={ref}>
        <mesh position={[0, half / 2, 0]} material={top}>
          <cylinderGeometry args={[radius, radius, half, 48, 1, true]} />
        </mesh>
        <mesh position={[0, half, 0]} material={top}>
          <sphereGeometry args={[radius, 48, 24, 0, Math.PI * 2, 0, Math.PI / 2]} />
        </mesh>
        <mesh position={[0, -half / 2, 0]} material={bottom}>
          <cylinderGeometry args={[radius, radius, half, 48, 1, true]} />
        </mesh>
        <mesh position={[0, -half, 0]} material={bottom}>
          <sphereGeometry args={[radius, 48, 24, 0, Math.PI * 2, Math.PI / 2, Math.PI / 2]} />
        </mesh>
        {/* the band where the two halves of a real capsule overlap */}
        <mesh>
          <cylinderGeometry args={[radius * 1.015, radius * 1.015, length * 0.035, 48]} />
          <meshPhysicalMaterial color="#1e1b4b" roughness={0.4} clearcoat={0.6} />
        </mesh>
      </group>
    </group>
  );
};

interface TabletProps {
  radius: number;
  thickness: number;
  color: string;
  position: [number, number, number];
  rotation: [number, number, number];
}

const Tablet: React.FC<TabletProps> = ({ radius, thickness, color, position, rotation }) => (
  <group position={position} rotation={rotation}>
    <mesh>
      <cylinderGeometry args={[radius, radius, thickness, 64]} />
      <meshPhysicalMaterial color={color} roughness={0.45} clearcoat={0.5} clearcoatRoughness={0.4} />
    </mesh>
    {/* score line across the face */}
    <mesh position={[0, thickness / 2 + 0.002, 0]}>
      <boxGeometry args={[radius * 1.5, 0.004, radius * 0.06]} />
      <meshStandardMaterial color="#0b1020" transparent opacity={0.22} />
    </mesh>
  </group>
);

const Rig: React.FC<{ still: boolean; children: React.ReactNode }> = ({ still, children }) => {
  const group = useRef<THREE.Group>(null);
  useFrame((state) => {
    const g = group.current;
    if (!g || still) return;
    const scroll = typeof window !== 'undefined' ? window.scrollY / Math.max(1, window.innerHeight) : 0;
    g.rotation.y = THREE.MathUtils.lerp(g.rotation.y, state.pointer.x * 0.35 + scroll * 0.6, 0.05);
    g.rotation.x = THREE.MathUtils.lerp(g.rotation.x, -state.pointer.y * 0.2, 0.05);
  });
  return <group ref={group}>{children}</group>;
};

const PillScene: React.FC<{ className?: string }> = ({ className }) => {
  const still = prefersReducedMotion();
  const floatSpeed = still ? 0 : 1.4;

  return (
    <div className={className} aria-hidden="true">
      <Canvas
        dpr={[1, 1.75]}
        frameloop={still ? 'demand' : 'always'}
        camera={{ position: [0, 0, 7.5], fov: 38 }}
        gl={{ antialias: true, alpha: true }}
      >
        <ambientLight intensity={0.45} />
        <directionalLight position={[3, 5, 4]} intensity={2.2} />
        <pointLight position={[-4, -2, 3]} intensity={30} color="#818cf8" />

        <Rig still={still}>
          <Float speed={floatSpeed} rotationIntensity={0.4} floatIntensity={0.9}>
            <Capsule radius={0.62} length={2.3} topColor="#6366f1" bottomColor="#eef0f8"
              position={[0.2, 0.2, 0]} rotation={[0.25, 0, -0.55]} spin={still ? 0 : 0.5} />
          </Float>
          <Float speed={floatSpeed * 1.2} rotationIntensity={0.8} floatIntensity={1.2}>
            <Capsule radius={0.24} length={0.85} topColor="#f59e0b" bottomColor="#eef0f8"
              position={[2.35, 0.2, -1]} rotation={[0.4, 0, 0.8]} spin={still ? 0 : 1.1} />
          </Float>
          <Float speed={floatSpeed} rotationIntensity={1.2} floatIntensity={1.1}>
            <Tablet radius={0.55} thickness={0.18} color="#f4f5fb" position={[-2.35, 0.45, 0.6]} rotation={[1.1, 0.3, 0.2]} />
          </Float>
          <Float speed={floatSpeed * 0.9} rotationIntensity={1.4} floatIntensity={1}>
            <Tablet radius={0.36} thickness={0.13} color="#818cf8" position={[2.1, 1.7, -0.6]} rotation={[0.6, 0.2, -0.4]} />
          </Float>
          <Float speed={floatSpeed * 1.3} rotationIntensity={1.6} floatIntensity={1.4}>
            <Tablet radius={0.22} thickness={0.09} color="#5eead4" position={[-1.6, 1.8, -1.4]} rotation={[0.9, 0, 0.5]} />
          </Float>
        </Rig>

        <Environment resolution={256}>
          <Lightformer intensity={2.5} position={[0, 4, 3]} scale={[8, 2, 1]} />
          <Lightformer intensity={1.2} color="#818cf8" position={[-5, 0, 2]} scale={[2, 6, 1]} />
          <Lightformer intensity={0.8} position={[5, -1, 2]} scale={[2, 5, 1]} />
        </Environment>
      </Canvas>
    </div>
  );
};

export default PillScene;
